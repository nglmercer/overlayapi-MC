# Getting Started

Get StreamOverlay running in under 5 minutes.

## Requirements

| Requirement | Version | Notes |
|-------------|---------|-------|
| JDK | 25+ | Targets Java 25 bytecode — baseline for Minecraft 26.x. Build and runtime both need ≥ 25. |
| Minecraft | 26.2 | Unobfuscated since 26.1; no Yarn/Official mappings layer. |
| Fabric Loader | 0.19.3+ | Matches `gradle.properties:6`. |
| Fabric API | 0.157.0+26.2 | Matches `gradle.properties:8`. |
| OS | Linux / macOS / Windows | Any platform that runs Minecraft Java. |

> No local Gradle install needed — use the wrapper (`./gradlew`).

## Install (player)

1. Install Fabric Loader 0.19.3+ for Minecraft 26.2.
2. Drop `streamoverlay-0.1.0.jar` and `fabric-api-0.157.0+26.2.jar` into `.minecraft/mods/`.
3. Launch the game once. The mod creates its config tree:

```text
.minecraft/config/streamoverlay/
  config.json       # validated config (see docs/configuration.md)
  token.txt         # generated bearer token, owner-readable only
  templates/        # your alert templates (JSON)
  assets/           # your local images and .ogg sounds
  cache/images/     # downloaded avatars (bounded, evicted automatically)
```

4. Seed the templates directory:

```bash
cp examples/templates/*.json ~/.minecraft/config/streamoverlay/templates/
```

Shipped templates (`examples/templates/donation.json:1`, `new_follower.json`) are solid-color smoke tests — they need no external images or sounds and work out of the box.

## First Verification (no media needed)

The two debug endpoints isolate problems. They touch no files, no network, and no media backend.

```bash
export STREAM_OVERLAY_TOKEN=$(cat ~/.minecraft/config/streamoverlay/token.txt)

# 1 — Liveness probe (no auth)
curl http://127.0.0.1:8765/v1/health
# → {"status":"ok"}

# 2 — Is the API reaching the HUD?
curl -X POST -H "Authorization: Bearer $STREAM_OVERLAY_TOKEN" \
  http://127.0.0.1:8765/v1/debug/test-alert
# → {"accepted":true,"alertId":"alert_1",...}
# Expect: magenta rectangle, top-right, 3 seconds.

# 3 — Is texture upload + blit working?
curl -X POST -H "Authorization: Bearer $STREAM_OVERLAY_TOKEN" \
  http://127.0.0.1:8765/v1/debug/test-image
# → {"accepted":true,"alertId":"alert_2",...}
# Expect: 64×64 checkerboard, same position, 3 seconds.
```

Both return `202 Accepted` with an `alertId`. Poll for the result:

```bash
curl -H "Authorization: Bearer $STREAM_OVERLAY_TOKEN" \
  http://127.0.0.1:8765/v1/alerts/alert_1
# → {"alertId":"alert_1","state":"PLAYING",...} → "FINISHED"
```

If the rectangle appears, the `REST → command queue → client thread → HUD` path is healthy (`src/main/java/dev/streamoverlay/api/RestServer.java:39`). If `test-image` appears too, Minecraft texture registration is healthy (`src/main/java/dev/streamoverlay/render/MinecraftDebugImageFactory.java`).

States you may see: `QUEUED`, `PLAYING`, `FINISHED`, `FAILED` (with a bounded single-line `error`), `CANCELLED`. See [Alerts & Templates](alerts-and-templates.md).

## Quick Manual Alert

```bash
# Play a named template (see docs/alerts-and-templates.md)
curl -X POST -H "Authorization: Bearer $STREAM_OVERLAY_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"template":"donation","variables":{}}' \
  http://127.0.0.1:8765/v1/alerts/play

# Or submit a raw spec directly
curl -X POST -H "Authorization: Bearer $STREAM_OVERLAY_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "durationMs": 4000,
    "elements": [{
      "id": "hello",
      "type": "solid",
      "color": 4278190335,
      "layout": {"anchor":"CENTER","x":0,"y":0,"width":300,"height":80}
    }]
  }' \
  http://127.0.0.1:8765/v1/alerts
```

## Where Files Live

| Path | Purpose |
|------|---------|
| `config.json` | All tunables. Validated and clamped on load — a bad value never prevents startup, it is coerced to the nearest valid default (`src/main/java/dev/streamoverlay/config/ModConfig.java:180`). |
| `token.txt` | `SecureRandom` bearer token, `600` permissions where the filesystem supports it. Never logged, never returned by `/v1/status`, never accepted as a query param. Delete to rotate. |
| `templates/*.json` | Alert templates loaded at startup. Copy from `examples/templates/`. |
| `assets/` | Local images / `.ogg` sounds. Referenced as `{"kind":"asset","path":"my-image.png"}` — path is resolved inside this root only. |
| `cache/images/` | Bounded disk cache for remote avatars (`src/main/java/dev/streamoverlay/cache/AssetCache.java:32`). |

## Next Steps

- **Configure limits and security** → [Configuration](configuration.md)
- **Integrate OBS / StreamElements / custom bot** → [REST API](rest-api.md)
- **Author alerts** → [Alerts & Templates](alerts-and-templates.md)
- **Understand rendering** → [Rendering & Layout](rendering-and-layout.md)
- **Troubleshoot** → [Development — Troubleshooting](development.md#troubleshooting)
