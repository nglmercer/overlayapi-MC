# StreamOverlay

A lightweight, **client-side Fabric mod for Minecraft Java 26.2** that turns the game into a live-streaming alert overlay. Local REST API in, HUD elements out — **no Chromium, WebView, HTML, CSS, or JavaScript**.

Profile pictures, static images, bounded animated GIFs, and Ogg sounds as anchored, z-ordered HUD elements. Video is an optional backend capability, disabled in the default build.

## At a Glance

- **Low idle cost** — bounded GPU uploads, strict cache limits, deterministic disposal (`NEW → LOADING → READY → PLAYING → FINISHED/FAILED → DISPOSED`).
- **Safe local control** — binds to `127.0.0.1:8765`, bearer-token auth, SSRF guards, all URLs/payloads treated as untrusted.
- **Vulkan-safe rendering** — all drawing through Minecraft/Blaze3D abstractions, never raw OpenGL (`OverlayRenderContext` + `MediaBackend` seam).
- **Client-side only** — no server broadcast, no browser runtime.

## Requirements

| Need | Version |
|------|---------|
| JDK | 25+ (targets Java 25 bytecode) |
| Minecraft | 26.2 |
| Fabric Loader | 0.19.3+ |
| Fabric API | 0.157.0+26.2 |

## Quick Start

```bash
./gradlew build        # builds build/libs/streamoverlay-0.1.0.jar + runs tests
./gradlew runClient    # dev client with the mod loaded
```

Install: drop `streamoverlay-0.1.0.jar` + Fabric API into `.minecraft/mods/`, launch once, then:

```bash
cp examples/templates/*.json ~/.minecraft/config/streamoverlay/templates/

export STREAM_OVERLAY_TOKEN=$(cat ~/.minecraft/config/streamoverlay/token.txt)
curl http://127.0.0.1:8765/v1/health
curl -X POST -H "Authorization: Bearer $STREAM_OVERLAY_TOKEN" \
  http://127.0.0.1:8765/v1/debug/test-alert   # magenta rect, 3s — no I/O
curl -X POST -H "Authorization: Bearer $STREAM_OVERLAY_TOKEN" \
  http://127.0.0.1:8765/v1/debug/test-image   # 64×64 checker, 3s — no I/O
```

Both debug endpoints return `202 {alertId}`; poll `GET /v1/alerts/{id}` for `QUEUED → PLAYING → FINISHED/FAILED`. See [Getting Started](docs/getting-started.md).

## Documentation

This README is the index. All detail lives in `docs/`:

| Guide | What it covers |
|-------|----------------|
| [Getting Started](docs/getting-started.md) | Install, first run, verify the API→HUD path, file layout |
| [Configuration](docs/configuration.md) | Full `config.json` reference — every key, default, and range |
| [REST API](docs/rest-api.md) | Endpoints, auth, error envelope, cURL cookbook, threading guarantee |
| [Alerts & Templates](docs/alerts-and-templates.md) | Alert spec schema, element types, lifecycle, queue & dedup |
| [Rendering & Layout](docs/rendering-and-layout.md) | Anchors, `OverlayLayout`, z-order, HUD integration, coordinate system |
| [Media & Cache](docs/media-and-cache.md) | Supported formats, `MediaBackend` seam, disk vs memory cache, fetch budgets |
| [Security](docs/security.md) | Threat model, bearer tokens, SSRF/URL policy, path safety |
| [Architecture](docs/architecture.md) | Package map, data flow, state machines, threading model |
| [Development](docs/development.md) | Build, toolchain note (26.2 unobfuscated), tests, troubleshooting |
| [Contributing](docs/contributing.md) | Agent contract, quick rules, DoD — human guide (normative: `AGENTS.md`) |

> `BUILDING.md` is a deprecated shim — see [Development](docs/development.md). `AGENTS.md:1` is the canonical agent contract.

## REST API — Preview

```
GET  /v1/health                  no auth — liveness
GET  /v1/status                  auth    — active/queued, backend caps
POST /v1/alerts/play             auth    — play a named template + variables
POST /v1/alerts                  auth    — direct alert spec
GET  /v1/alerts/{id}            auth    — poll alert state
POST /v1/alerts/{id}/cancel     auth    — cancel queued/playing
POST /v1/debug/test-alert       auth    — solid-color HUD smoke test
POST /v1/debug/test-image       auth    — texture-upload smoke test
```

Full reference → [REST API](docs/rest-api.md). Auth is `Authorization: Bearer <token>` from `token.txt`; no handler ever touches Minecraft state — commands are marshalled to the client thread.

## Configuration — Preview

All settings in `.minecraft/config/streamoverlay/config.json` (validated & clamped on load; see [Configuration](docs/configuration.md)):

- `api.bind` / `api.port` — default `127.0.0.1:8765` (off-loopback forces auth on).
- `alerts` — queue limits, duration caps, dedup window, per-alert element cap.
- `media` — remote HTTPS/HTTP policy, SSRF guards (`allowPrivateNetworks`, `allowedHosts`), size & dimension caps.
- `cache` — disk/memory limits for cached avatars.

Example with defaults → `examples/config.json`.

## Architecture — Preview

```
api/        REST server, JSON codec
command/    bounded queue → client thread
alert/      lifecycle, parser, templates, dedup
overlay/    anchored HUD, z-order, opacity
render/     Minecraft-native image decode/upload
media/      MediaBackend abstraction (Minecraft + optional WaterMedia seam)
audio/      Ogg via SoundManager
cache/      bounded downloader + disk/memory caches
config/     validated immutable snapshot
security/   tokens, UrlPolicy, path resolver
```

Detail + data-flow diagram → [Architecture](docs/architecture.md).

## Security Model

- All URLs/payloads untrusted. SSRF blocked (private/loopback/link-local, `169.254.169.254`, `100.64/10`, `fc00::/7`, etc.); remote HTTP off by default.
- Asset/template paths resolved through a normalized, symlink-safe root — no escape.
- No arbitrary code, shell, or unrestricted `file://`.
- `WATERMeDIA` types never leak into domain/API layers (behind `MediaBackend`).

Detail → [Security](docs/security.md).

## License

Client-side mod for personal streaming use. Before shipping or monetizing a build that includes WATERMeDIA, verify its current license and obtain any required permission.
