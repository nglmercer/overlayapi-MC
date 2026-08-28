# Development

Build, test, and contribute to StreamOverlay.

## Requirements

- **JDK 25+** — the build targets Java 25 bytecode, baseline for Minecraft 26.x (`build.gradle:42`). The build runs on whatever JDK ≥ 25 `JAVA_HOME` points at; `options.release = 25` keeps output portable (`build.gradle:52`).
- No local Gradle install — use the wrapper.

## Build

```bash
./gradlew build        # compiles, runs tests, produces the mod jar
./gradlew test         # unit tests only
./gradlew runClient    # dev client with the mod loaded
```

Output: `build/libs/streamoverlay-0.1.0.jar` (version from `gradle.properties:10`).

## Toolchain — Minecraft 26.2 Unobfuscated

Minecraft 26.1+ ships **unobfuscated** with parameter names; Mojang no longer publishes `client_mappings` and Fabric dropped Yarn from that version. Consequences baked into `build.gradle:1`:

| Old (≤ 1.21.x) | This project |
|---------------|--------------|
| `id 'fabric-loom'` | `id 'net.fabricmc.fabric-loom'` — non-remapping plugin id |
| `mappings loom.officialMojangMappings()` | no `mappings` dependency |
| `modImplementation` | plain `implementation` — nothing is remapped |

Using the old plugin id fails with `Failed to find official mojang mappings for 26.2`.

Verified against `meta.fabricmc.net`, `maven.fabricmc.net`, `piston-meta.mojang.com` on 2026-08-12 (`BUILDING.md:35`):

```properties
minecraft_version=26.2
loader_version=0.19.3
loom_version=1.17.19
fabric_api_version=0.157.0+26.2
```

## Project Layout

```
build.gradle            # net.fabricmc.fabric-loom, Java 25, deps
gradle.properties       # versions (single source of truth)
settings.gradle
src/main/java/dev/streamoverlay/
  api/                  # REST server
  command/              # client-thread command queue
  alert/                # lifecycle, parser, templates, dedup
  overlay/              # HUD layout + state machine
  render/               # Minecraft-native image decode/upload
  media/                # MediaBackend abstraction (+ watermedia seam)
  audio/                # Ogg via SoundManager
  cache/                # AssetCache + RemoteAssetDownloader
  config/               # ModConfig (validated record) + ConfigManager
  security/             # TokenManager, UrlPolicy, AssetPathResolver
  mixin/                # SoundManagerAccessor, SoundEngineAccessor
src/main/resources/
  fabric.mod.json
  streamoverlay.client.mixins.json
src/test/java/dev/streamoverlay/
  AlertSpecParserTest, SecurityPolicyTest, RestServerTest, ...
examples/
  config.json           # full config with defaults
  templates/            # donation.json, new_follower.json
  assets/               # (user-supplied)
docs/                   # this site
```

## Testing

Tests are plain JUnit 5 (`build.gradle:28`), no Minecraft runtime required — rendering is behind `OverlayRenderContext` / `BackendCapabilities` seams, and HTTP is tested against `RestServer` directly.

```bash
./gradlew test --tests "dev.streamoverlay.AlertSpecParserTest"
./gradlew test --tests "dev.streamoverlay.SecurityPolicyTest"
./gradlew test --tests "dev.streamoverlay.RestServerTest"
```

Key suites:

| Test | What it covers |
|------|----------------|
| `AlertSpecParserTest` | Element schema, limits, type coercion, duplicate ids |
| `SecurityPolicyTest` | `UrlPolicy` (SSRF, scheme, host allow-list, redirects), `AssetPathResolver` escapes |
| `RestServerTest` | Auth, routing, error envelope, queue saturation |
| `AssetCacheTest` | Hash keys, LRU + age eviction, atomic writes |
| `AlertLifecycleTest` | `QUEUED → PLAYING → FINISHED/FAILED`, promotion, dedup |
| `LayoutSolverTest` | Anchor math, `PIXELS` vs `PERCENT` |
| `OverlayManagerTest` | `zIndex` sort, `isVisible`, exception isolation |

When you add a parser, state machine, coordinate transform, cache rule, queue rule, or security rule, add a test — it is part of "done" (`AGENTS.md:40`).

## Definition of Done

A change is not complete until (`AGENTS.md:40`):

- [ ] It compiles (`./gradlew build`).
- [ ] Relevant tests pass.
- [ ] Resources are disposed on failure as well as success.
- [ ] No blocking network/media work runs on the render thread.
- [ ] No REST handler touches GPU/Minecraft state directly.
- [ ] Input validation exists for new external inputs.
- [ ] Docs and `examples/` remain consistent (update `docs/` and `examples/config.json` when an endpoint, config key, lifecycle state, or decision changes).

## Code Style

- Small, testable classes with explicit ownership — avoid giant singleton managers.
- Immutable DTOs/records for API inputs.
- Validate before enqueueing commands.
- Fail closed for security-sensitive config.
- Structured logging; never log bearer tokens.
- No comments that restate the obvious; keep comments concise and operational.

## Rendering Rule

Do not call raw OpenGL from ordinary mod code. Go through `OverlayRenderContext` / Minecraft `GuiGraphics` / `RenderSystem` abstractions. If you need to touch the GPU differently for Vulkan vs GL, isolate it behind `MediaBackend` and prove compatibility.

## Troubleshooting

| Symptom | Likely cause | Fix |
|---------|--------------|-----|
| `Failed to find official mojang mappings for 26.2` | Used `fabric-loom` instead of `net.fabricmc.fabric-loom` | Use `net.fabricmc.fabric-loom` with no `mappings` block (`build.gradle:3`). |
| `401 unauthorized` | Missing/wrong `Authorization` header, or token rotated | `cat token.txt` and export `STREAM_OVERLAY_TOKEN`. If bound off loopback, auth is forced on. |
| `503 unavailable` / `alert queue is full` | `alerts.maxQueued` hit or `commands` saturated | Increase `maxQueued`/`commandQueueCapacity` or slow the caller. |
| `400 invalid` with a parser message | Bad JSON or out-of-range field | Check `elements[].id` length, `durationMs` bounds, `type` spelling, `layout.width/height`. |
| `test-alert` works, `test-image` fails | Texture upload path broken | Check `HudOverlayRenderer` / `MinecraftImageHandle` registration; see logs. |
| Nothing renders at all | HUD callback not registered or `OverlayManager` never attached | Confirm `StreamOverlayClient` init runs; check `GET /v1/status` for `activeAlerts`. |
| Remote image `FAILED` | SSRF block, byte/pixel cap, or host not in `allowedHosts` | Check `media.*` in `config.json`; see `media-and-cache.md` and `security.md`. |
| `video` element always `FAILED` | No backend with `supportsVideo()` | Expected — video is disabled in the default build. See `media-and-cache.md`. |
| Cache grows too large | `maxDiskBytes`/`maxEntries` too high | Lower them; note disk cache and memory texture cache are separate. |

## Working with Templates

```bash
# Edit templates
$EDITOR ~/.minecraft/config/streamoverlay/templates/donation.json

# Validate against the parser without running the game
./gradlew test --tests "dev.streamoverlay.AlertSpecParserTest"

# Play it
curl -X POST -H "Authorization: Bearer $STREAM_OVERLAY_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"template":"donation","variables":{}}' \
  http://127.0.0.1:8765/v1/alerts/play
```

See [Alerts & Templates](alerts-and-templates.md) for the schema.
