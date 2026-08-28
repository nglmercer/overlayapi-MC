# Configuration

All settings live in `.minecraft/config/streamoverlay/config.json`. The file is validated on load (`src/main/java/dev/streamoverlay/config/ModConfig.java:180`): out-of-range values are **clamped** to the nearest valid default so a typo never prevents startup. Missing sections are filled from defaults (`ModConfig.defaults():171`).

Full example: `examples/config.json:1`. Every field below shows its default, allowed range, and where it is enforced.

## `api`

Controls the local control surface (`src/main/java/dev/streamoverlay/api/RestServer.java:76`).

| Key | Default | Range | Description |
|-----|---------|-------|-------------|
| `enabled` | `true` | bool | Master switch. When `false` no socket is opened. |
| `bind` | `"127.0.0.1"` | string | Address to bind. Defaults to loopback. Blank → `127.0.0.1`. |
| `port` | `8765` | 1–65535 | TCP port. |
| `authRequired` | `true` | bool | Bearer-token auth. **Fail-closed:** forced to `true` whenever `bind` is not loopback (`127.0.0.1`, `::1`, `localhost`) — `ModConfig.Api.validated():38`. |
| `maxRequestBytes` | `65536` | 1024–4 MiB | Max JSON body. Oversize → `413`. |
| `backlog` | `16` | 1–256 | `HttpServer` backlog. |

```json
{
  "api": {
    "enabled": true,
    "bind": "127.0.0.1",
    "port": 8765,
    "authRequired": true,
    "maxRequestBytes": 65536,
    "backlog": 16
  }
}
```

> **Binding off loopback** logs a warning (`RestServer.java:83`) and forces auth on. Do this only behind a trusted reverse proxy.

## `alerts`

Queue and playback policy (`src/main/java/dev/streamoverlay/alert/AlertManager.java:32`).

| Key | Default | Range | Description |
|-----|---------|-------|-------------|
| `maxQueued` | `32` | 1–1024 | Waiting alerts before rejection. Full → `503` / `QUEUE_FULL`. |
| `maxActive` | `3` | 1–32 | Concurrently playing alerts. |
| `defaultDurationMs` | `5000` | 100–`maxDurationMs` | Used when an alert omits `durationMs`. |
| `maxDurationMs` | `30000` | 100–600000 (10 min) | Upper cap; larger values are clamped. |
| `duplicateEventRetentionMs` | `300000` | 0–86400000 | Deduplication window for `eventId`. `0` disables dedup. |
| `maxElementsPerAlert` | `16` | 1–64 | Elements per alert — hard limit before `400`. |
| `commandQueueCapacity` | `256` | 8–4096 | Bounded `ClientCommandQueue` (`src/main/java/dev/streamoverlay/command/ClientCommandQueue.java`). HTTP → client thread handoff. Full → `503`. |

Alerts are `QUEUED` until a slot frees; finished alerts are retired **before** queued ones are promoted so there is no one-tick gap (`AlertManager.java:98`). See [Alerts & Templates](alerts-and-templates.md).

## `media`

Remote-fetch and decode budgets (`src/main/java/dev/streamoverlay/config/ModConfig.java:80`, `src/main/java/dev/streamoverlay/cache/RemoteAssetDownloader.java`).

| Key | Default | Range | Description |
|-----|---------|-------|-------------|
| `allowRemoteHttps` | `true` | bool | Allow `https://` media URLs. |
| `allowRemoteHttp` | `false` | bool | Allow `http://` URLs. **HTTPS-only by default** — opt in only for a local dev server. |
| `allowPrivateNetworks` | `false` | bool | Allow hosts resolving to private/loopback/link-local. Off by default (SSRF guard). |
| `allowedHosts` | `[]` | string[] | Allow-list. Empty = any public HTTPS host. Entries like `".example.com"` match subdomains. See [Security](security.md). |
| `maxDownloadBytes` | `20971520` (20 MiB) | 1 KiB–512 MiB | Per-download byte cap. |
| `maxImagePixels` | `16777216` (16 MP) | 1 Ki–268 MP | Pixel-count budget (prevents decompression bombs). |
| `maxImageWidth` | `8192` | 16–16384 | Decoded image width cap. |
| `maxImageHeight` | `8192` | 16–16384 | Decoded image height cap. |
| `maxVideoWidth` | `1920` | 16–7680 | Video width cap (when a video backend reports `supportsVideo()`). |
| `maxVideoHeight` | `1080` | 16–4320 | Video height cap. |
| `maxConcurrentDownloads` | `4` | 1–32 | Parallel remote fetches. |
| `maxConcurrentVideos` | `2` | 1–8 | Parallel video decodes. |
| `connectTimeoutMs` | `5000` | 250–60000 | HTTP connect timeout. |
| `readTimeoutMs` | `15000` | 250–300000 | HTTP read timeout. |
| `maxRedirects` | `3` | 0–10 | Max HTTP redirects followed. Each redirect is re-validated against `UrlPolicy`. |

> For a local dev HTTP server, set `allowRemoteHttp: true` and `allowPrivateNetworks: true` together. For normal operation prefer `asset` sources or public HTTPS.

## `cache`

Bounded on-disk cache for downloaded bytes (`src/main/java/dev/streamoverlay/cache/AssetCache.java:32`).

| Key | Default | Range | Description |
|-----|---------|-------|-------------|
| `enabled` | `true` | bool | Master switch. When `false` every `get()` is a miss. |
| `maxDiskBytes` | `268435456` (256 MiB) | 1 MiB–8 GiB | Total bytes before LRU eviction. Oversize single entries are not cached. |
| `maxEntries` | `1000` | 1–100000 | Entry count cap (LRU after age eviction). |
| `maxAgeDays` | `30` | 1–3650 | Max age before eviction, checked on every `put()`. |
| `maxMemoryTextures` | `64` | 1–1024 | In-memory GPU texture cap (`MinecraftMediaBackend`). |

Keys are `SHA-256(url)` — URLs never become filenames (`AssetCache.java:132`). Eviction is age → LRU and runs after writes, never on the render thread (`AssetCache.java:83`). This cache stores **compressed bytes**; GPU textures are a separate, smaller LRU.

## `audio`

| Key | Default | Range | Description |
|-----|---------|-------|-------------|
| `masterVolume` | `1.0` | 0.0–1.0 | Global multiplier. Non-finite values are coerced to `1.0`. |

## Reloading

Editing `config.json` while the game is running requires a restart (or a world reload that re-creates `ConfigManager`). The validated snapshot is `record`-immutable and swapped atomically (`ModConfig.java:12`), so mid-flight alerts keep the config they started with.

## Security-Relevant Defaults

Fail-closed choices are deliberate:

- `bind` defaults to `127.0.0.1`; off-loopback forces `authRequired: true`.
- Remote HTTP is off; private networks are off.
- `UrlPolicy` blocks `file:`, `jar:`, `data:`, `javascript:` and every non-`http`/`https` scheme (`src/main/java/dev/streamoverlay/security/UrlPolicy.java:68`).
- Asset paths are resolved through a symlink-safe, normalized root (`src/main/java/dev/streamoverlay/security/AssetPathResolver.java`).

See [Security](security.md) for the full threat model.
