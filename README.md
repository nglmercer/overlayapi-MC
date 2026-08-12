# StreamOverlay

A lightweight, **client-side Fabric mod for Minecraft Java 26.2** that turns the
game into a live-streaming alert overlay. It exposes a small **local REST API**
and renders **profile pictures, static/animated images, short video clips, and
sounds** as configurable HUD elements — **without Chromium, WebView, HTML, CSS,
or JavaScript**.

## Goals

- Low idle CPU usage, bounded GPU uploads, and predictable cleanup after media ends.
- Fast alert startup and a safe, local-only remote-control surface.
- All rendering goes through Minecraft/Blaze3D abstractions (no raw OpenGL).
  Minecraft 26.2 ships an optional Vulkan backend, so this is a hard requirement.
- No browser runtime, ever. This is not an in-game web browser.

## Requirements

- JDK 25 or newer (targets Java 25 bytecode, the baseline for Minecraft 26.x).
- Fabric Loader 0.19.3+ for Minecraft 26.2.
- Fabric API.

## Build

```bash
./gradlew build        # builds build/libs/streamoverlay-0.1.0.jar and runs the tests
./gradlew test         # unit tests only
./gradlew runClient    # development client with the mod loaded
```

### Minecraft 26.2 toolchain note

Minecraft 26.1+ ships **unobfuscated** with parameter names, and Mojang no
longer publishes `client_mappings`. Fabric dropped Yarn from that version. This
project therefore uses the `net.fabricmc.fabric-loom` plugin id with **no**
`mappings` dependency and plain `implementation` instead of `modImplementation`.
Using the old `fabric-loom` id fails with
`Failed to find official mojang mappings for 26.2`.

## Install

1. Install Fabric Loader 0.19.3+ for Minecraft 26.2.
2. Drop `streamoverlay-0.1.0.jar` and Fabric API into `.minecraft/mods/`.
3. Start the game once. The mod creates:

   ```text
   .minecraft/config/streamoverlay/
     config.json     defaults; see examples/config.json
     token.txt       generated bearer token, owner-readable only
     templates/      your alert templates
     assets/         your images and .ogg sounds
     cache/images/   downloaded avatars
   ```

4. Copy `examples/templates/` into `templates/` to get started.

## Configuration

All settings live in `config.json`. Highlights (see `examples/config.json` for
the full schema):

- `api.bind` / `api.port` — defaults to `127.0.0.1:8765` (local-only).
- `api.authRequired` — bearer-token auth; a token is generated into `token.txt`.
- `alerts` — queue limits, default/max duration, deduplication window, per-alert
  element cap.
- `media` — remote HTTPS/HTTP policy, SSRF guards (`allowPrivateNetworks`,
  `allowedHosts`), and strict size/dimension caps for downloads and video.
- `cache` — disk/memory limits for cached profile images.

## REST API

The server binds to `127.0.0.1` by default. Authenticated endpoints require
`Authorization: Bearer <token>`. The token is never logged and never accepted in
a query parameter.

| Method | Path                    | Auth | Description                                  |
| ------ | ----------------------- | ---- | -------------------------------------------- |
| GET    | `/v1/health`            | no   | Liveness probe.                              |
| GET    | `/v1/status`            | yes  | Active alerts, queue depth, backend caps.    |
| POST   | `/v1/alerts/play`       | yes  | Submit an alert (spec or named template).    |
| GET    | `/v1/alerts`            | yes  | List active and queued alerts.               |
| GET    | `/v1/alerts/{id}`       | yes  | Status of a specific alert.                  |
| POST   | `/v1/alerts/{id}/cancel`| yes  | Cancel a specific alert.                     |
| POST   | `/v1/debug/test-alert`  | yes  | Draws a magenta rectangle for 3s (no I/O).   |

Request threads never touch Minecraft rendering state; commands are marshalled
onto the client/render thread before any GPU or game mutation.

### Quick check

```bash
export STREAM_OVERLAY_TOKEN=$(cat ~/.minecraft/config/streamoverlay/token.txt)

curl http://127.0.0.1:8765/v1/health

curl -X POST -H "Authorization: Bearer $STREAM_OVERLAY_TOKEN" \
  http://127.0.0.1:8765/v1/debug/test-alert
```

`debug/test-alert` touches no files, no network, and no media backend. If the
rectangle appears, the API-to-HUD path is healthy and any further problem is in
media loading.

## Architecture

- `api/` — REST server, JSON codec, status reporting.
- `command/` — bounded queue that hands validated commands to the client thread.
- `alert/` — alert lifecycle (`NEW → LOADING → READY → PLAYING → FINISHED/FAILED →
  DISPOSED`), spec parser, templates, deduplication, and queue policy.
- `overlay/` — anchored, z-ordered HUD layout with opacity (images, video, solid
  color).
- `audio/` — Ogg alert sounds through Minecraft's audio system.
- `media/` — `MediaBackend` abstraction; `MinecraftMediaBackend` (image/audio)
  and a `WaterMediaBackend` seam for video. Business logic never hard-wires to a
  specific backend.
- `cache/` — bounded remote-asset downloader with disk and memory limits.
- `config/` — controlled directory layout and validated configuration.

## Multimedia backend note

WATERMeDIA v3 is a **candidate** video backend, not an architectural
requirement. Its current license restricts commercial use without separate
permission, so the project uses a backend abstraction and must not hard-wire
business logic to it. Video playback is stubbed (no backend currently reports
`supportsVideo()`); image and audio are fully working through Minecraft-native
paths.

## Security model

- All URLs and REST payloads are treated as untrusted input.
- SSRF protection: private/loopback networks are blocked by default; remote HTTP
  is disabled by default (HTTPS only).
- Filesystem access to assets/templates/cache resolves through a normalized,
  symlink-safe root so paths cannot escape the config directory.
- No arbitrary code execution, shell commands, or unrestricted `file://` access.

## License

Client-side mod for personal streaming use. Before shipping or monetizing a build
that uses WATERMeDIA, verify its current license and obtain any required
permission.
