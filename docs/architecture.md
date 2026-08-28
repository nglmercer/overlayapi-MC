# Architecture

How the mod is layered, how data flows, and where to look when you change something.

## Overview

```
                 ┌──────────────┐
  bot / OBS ────▶│  REST API    │  RestServer (4 threads)
                 │  /v1/*       │  authenticate → parse → validate → enqueue
                 └──────┬───────┘
                        │ ClientCommandQueue (bounded, 256)
                        ▼
                 ┌──────────────┐
                 │ Client Thread│  drain queue → build AlertInstance
                 │ AlertManager │  dedup → queue (maxQueued) → active (maxActive)
                 │ OverlayMgr   │  attach / detach → sorted draw list
                 │ Audio        │  SoundManager
                 └──────┬───────┘
                        │ OverlayRenderContext (GuiGraphics)
                        ▼
                    HUD render per frame
```

No arrow goes the other way. REST threads never touch rendering state.

## Packages

| Package | Responsibility | Key files |
|---------|---------------|-----------|
| `api/` | Local REST control surface, JSON codec, status reporting. | `RestServer.java:43`, `JsonCodec.java`, `StatusProvider.java` |
| `command/` | Bounded queue that hands validated commands to the client thread. | `ClientCommandQueue.java`, `PlayAlertCommand.java`, `CancelAlertCommand.java`, `DebugImageCommand.java` |
| `alert/` | Lifecycle, spec parsing, templates, deduplication, queue policy. | `AlertManager.java:32`, `AlertSpecParser.java:26`, `AlertTemplateRepository.java`, `EventDeduplicator.java` |
| `overlay/` | Anchored, z-ordered HUD layout; `OverlayState` state machine. | `OverlayManager.java:19`, `OverlayLayout.java:10`, `Anchor.java:10`, `LayoutSolver.java`, `ScreenRect.java` |
| `render/` | Minecraft-native image decode + texture upload; debug image factory. | `MinecraftImageDecoder.java`, `MinecraftImageHandle.java`, `AnimatedMinecraftImageHandle.java`, `HudOverlayRenderer.java`, `MinecraftDebugImageFactory.java` |
| `media/` | `MediaBackend` abstraction; `MinecraftMediaBackend` + `WaterMediaBackend` seam. | `MediaBackend.java:10`, `MinecraftMediaBackend.java`, `watermedia/WaterMediaBackend.java` |
| `audio/` | Ogg alert sounds via Minecraft audio. | `MinecraftAudioHandle.java`, `AudioElement.java` |
| `cache/` | Bounded remote-asset downloader + disk/memory caches. | `AssetCache.java:32`, `RemoteAssetDownloader.java` |
| `config/` | Controlled directory layout and validated immutable snapshot. | `ModConfig.java:12`, `ConfigManager.java`, `ConfigPaths.java` |
| `security/` | Token, URL policy (SSRF), asset path resolver. | `TokenManager.java`, `UrlPolicy.java:18`, `AssetPathResolver.java` |
| `mixin/` | Minimal mixins for audio access. | `SoundManagerAccessor.java`, `SoundEngineAccessor.java` |

Dependency rule: **`media/` depends on `security/` and `config/`; `overlay/` and `alert/` depend on `media/` only through `MediaBackend`**. Nothing in `alert/`, `api/`, or `overlay/` imports a concrete backend or `watermedia` type — `MediaBackend.java:8` is the seam.

```
api ──► command ──► alert ──► overlay
              │         │
              └─────────┴──► media (interface) ◄── minecraft backend
                                                    watermedia backend (optional)
                          cache ◄── security ◄── config
```

## Data Flow — Playing an Alert

1. **HTTP ingress** (`RestServer.route():133`) — `dispatch()` catches `ApiException` → error envelope; unhandled `RuntimeException` → generic `500` without leaking a message.
2. **Auth** (`authenticate():319`) — bearer check, fail-closed, rate-limited logging.
3. **Parse + validate** (`AlertSpecParser.parseAlertRequest()` / `parsePlayRequest()`) — explicit, reflective-free, bounded. Throws `ValidationException` → `400`. Template lookup is `templates.find()` → `404` when unknown.
4. **Enqueue** (`accept():248`) — `nextAlertId()` (`alert_<seq>`), `commands.offer()`. Full → `503`. Then `alerts.registerPending()` so a fast poller sees `QUEUED` before the client thread drains the command.
5. **Drain on client thread** (`ClientExecutor` / `StreamOverlayClient` tick) — `commands.drain()` → `ClientCommand.execute(ClientCommandContext)`.
6. **Build** (`ElementFactory`) — resolve `SourceSpec` (asset / remote / variable), check `UrlPolicy` + `AssetPathResolver`, fetch/decode via `MediaBackend`. Failures produce a `FAILED` element; an alert where every element failed is warned (`AlertManager.retire():135`) but still goes `FAILED → DISPOSED`.
7. **Queue policy** (`AlertManager.submit():75`) — dedup first (`EventDeduplicator.tryAccept()`), then capacity (`maxQueued`). Rejected alerts are disposed immediately and published as `FAILED`.
8. **Promotion** (`AlertManager.tick():101`) — finished actives retired before queued promoted (no one-tick gap). Newly promoted alerts call `start(nowNanos)` → `PLAYING` and `overlayManager.attach()`.
9. **Render** (`OverlayManager.render():49`) — collects `isVisible()` elements (`READY` or `PLAYING`), sorts by `zIndex` then `sequence`, draws via `OverlayRenderContext`. One element's exception cancels only that element.
10. **Finish** — alert duration expires → element `FINISHED` → `retire()` → `overlayManager.detach()` → `instance.dispose()` → publish `FINISHED`. Status map trimmed to 512 terminal entries.

## State Machines

- **Alert:** `QUEUED → PLAYING → FINISHED / FAILED / CANCELLED` (`AlertState.java:4`).
- **Element:** `NEW → LOADING → READY → PLAYING → FINISHED / FAILED / CANCELLED → DISPOSED` (`OverlayState.java:13`). `canTransitionTo()` is enumerated — a backend cannot skip states.

Both publish through the `ConcurrentHashMap` (`AlertManager.statuses:45`) so `GET /v1/alerts/{id}` is thread-safe without synchronizing the client thread.

## Threading Model

| Thread | Work | Must not |
|--------|------|----------|
| HTTP pool (4, `streamoverlay-http`) | Auth, JSON parse, validation, `offer()` | Touch `OverlayManager`, `MediaBackend`, `GuiGraphics`, `SoundManager`. |
| Client thread | Drain queue, build elements, `attach/detach`, `tick()`, `dispose()` | Block on network / heavy decode. |
| Render thread | `OverlayManager.render()` per frame | Allocate per-element, block on I/O. |
| Downloader threads | `RemoteAssetDownloader` I/O | Touch GPU state (upload is marshalled). |

Violating a "must not" is a correctness bug — it can deadlock, corrupt GPU state under Vulkan, or hitch the frame.

## Config & Ownership

- `ModConfig` is a `record` with `validated()` that clamps every field (`ModConfig.java:180`). Instances are immutable snapshots swapped atomically; mid-flight alerts keep the snapshot they started with.
- `ConfigManager` owns the directory layout under `config/streamoverlay/` and never lets a path escape that root.
- `TokenManager` owns generation and constant-time comparison of the bearer token.

## Media Backend Seam

`MediaBackend` is the only contract between application code and decoding:

- `capabilities()` drives `GET /v1/status` and the decision to accept `VIDEO`.
- `loadImage()` may decode off the render thread; the handle's `upload()` is marshalled.
- `close()` frees decoders; video decoders do not outlive the alert unless reuse is explicitly configured.
- `MinecraftMediaBackend` is always present; `WaterMediaBackend` is a compile-optional seam — the build is not broken when it is absent, and the core never imports `watermedia` types.

## Error Handling Philosophy

- Parser / policy failures → `ValidationException` / `PolicyException` → `400` with the message.
- Queue saturation → `ApiError.unavailable()` → `503`.
- Element decode failure → element `FAILED`; alert `FAILED` only if every element failed.
- Unhandled `RuntimeException` in a handler → logged with `requestId`, generic `500` to the caller.
- Unhandled exception in `OverlayManager.render()` → one element cancelled, rest of the frame still drawn.

## Where to Change What

| Change | Files to touch |
|--------|---------------|
| New endpoint | `api/RestServer.java:150` route + handler, `api/JsonCodec.java`, tests in `src/test/java/dev/streamoverlay/RestServerTest.java` |
| New element field | `alert/ElementSpec.java:10`, `alert/AlertSpecParser.java:120`, `overlay/OverlayLayout.java` if layout |
| New anchor or size mode | `overlay/Anchor.java:10`, `overlay/SizeMode.java`, parser + `LayoutSolver` |
| New source kind | `alert/SourceSpec.java:10`, `alert/AlertSpecParser.java:151`, `security/UrlPolicy` or `AssetPathResolver` |
| New cache rule | `cache/AssetCache.java:83`, `cache/RemoteAssetDownloader.java`, `config/ModConfig.java:138` |
| New backend | Implement `media/MediaBackend.java:10`, register via `BackendCapabilities`, keep imports out of `alert/`/`api/`/`overlay/` |
