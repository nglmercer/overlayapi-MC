# Media & Cache

Supported media, backend abstraction, and the bounded cache that keeps avatars fast without eating disk or VRAM.

## Supported Media

| Kind | Formats | Path | Notes |
|------|---------|------|-------|
| Still image | PNG, JPEG | `MinecraftMediaBackend` → `MinecraftImageDecoder` | Decoded off the render thread; uploaded on it. |
| Animated image | Bounded GIF | `ImagePipeline` + `AnimatedMinecraftImageHandle` | Frame count and pixel budget capped; not an unbounded animation. |
| Audio | Ogg Vorbis (`.ogg`) | `MinecraftAudioHandle` via `SoundManager` | Played through Minecraft's audio system (`mixin/SoundManagerAccessor.java`). |
| Solid color | — | `SolidColorElement` | No file, no decode. ARGB `uint32`. Always available. |
| Video | mp4 / webm (backend-dependent) | `WaterMediaBackend` *seam only* | **Disabled by default.** Enabled only when a backend reports `supportsVideo()` (`BackendCapabilities`). Business logic never hard-wires to a specific backend (`MediaBackend.java:8`). |

> Chromium / CEF / WebView / HTML / CSS / JS are never used. All media is decoded and rendered through Minecraft/Blaze3D or through a `MediaBackend` adapter.

### Image Pipeline

`src/main/java/dev/streamoverlay/media/image/ImagePipeline.java` — fetch → validate → decode → upload:

1. Resolve `SourceSpec` (asset path or `UrlPolicy`-checked URL).
2. Enforce `media.maxDownloadBytes` while streaming (`RemoteAssetDownloader`).
3. Check pixel/dimension caps (`maxImagePixels`, `maxImageWidth/Height`) **before** full decode to prevent decompression bombs.
4. Decode to RGBA (`MinecraftImageDecoder`).
5. Register as a Minecraft `DynamicTexture` on the render thread (`MinecraftImageHandle`).

Animated GIFs produce an `AnimatedMinecraftImageHandle` that advances frames on tick. Each frame is a sub-rect of the same texture — no per-frame allocation.

### Media Lifecycle

Every handle obeys `NEW → LOADING → READY → PLAYING → FINISHED/FAILED → DISPOSED` (`src/main/java/dev/streamoverlay/overlay/OverlayState.java:13`). Transitions are enumerated (`canTransitionTo()`), so a backend reporting states out of order cannot leave an element in an inconsistent shape. `DISPOSED` always frees the texture / sound / decoder, on success and on failure. Video decoders do not outlive the alert unless explicitly configured for reuse.

## `MediaBackend` Abstraction

`src/main/java/dev/streamoverlay/media/MediaBackend.java:10`:

```java
public interface MediaBackend extends AutoCloseable {
    BackendCapabilities capabilities();
    ImageHandle loadImage(MediaSource source, ImageLoadOptions options) throws MediaException;
    VideoHandle createVideo(MediaSource source, VideoOptions options) throws MediaException;
    AudioHandle createAudio(MediaSource source, AudioOptions options) throws MediaException;
    void close();
}
```

- `MinecraftMediaBackend` — default. Images + audio + GIF + solids. `supportsVideo() == false`.
- `WaterMediaBackend` — candidate video backend behind the same interface (`src/main/java/dev/streamoverlay/media/watermedia/WaterMediaBackend.java`). No `WATERMeDIA` types leak into `alert/`, `api/`, or `overlay/` layers — every consumer depends only on `MediaBackend` and its handle types. This keeps the multimedia library replaceable for licensing reasons and prevents vendor lock-in.

`BackendCapabilities` drives both the HUD (`/v1/status → backendReady`) and the decision to accept a `video` element — a `VIDEO` spec when `supportsVideo()` is false is `FAILED` with a bounded message, not a crash.

### Licensing Note

WATERMeDIA v3's current license restricts commercial use without separate permission. The project **must not** hard-wire business logic to it and must verify the license before shipping or monetizing a build that includes it. See `AGENTS.md:14`.

## Remote Fetching

`RemoteAssetDownloader` streams with explicit budgets:

- `media.maxDownloadBytes` — hard cap; oversize → `MediaException` → element `FAILED`.
- `media.maxConcurrentDownloads` — parallelism cap.
- `media.connectTimeoutMs` / `readTimeoutMs` — per-fetch timeouts.
- `media.maxRedirects` — each redirect is re-validated against `UrlPolicy` (including SSRF re-check of the new host) — a permitted public host cannot redirect at a loopback/metadata address.
- Private / loopback / link-local destinations are blocked unless `allowPrivateNetworks: true` (`src/main/java/dev/streamoverlay/security/UrlPolicy.java:95`).

Remote HTTP (`http://`) is disabled unless `allowRemoteHttp: true`. For a local dev server set both `allowRemoteHttp` and `allowPrivateNetworks` to `true`; for normal use prefer `asset` sources or public `https://`.

## Cache

Two caches, two budgets — intentionally separate:

### Disk Cache — Compressed Bytes

`src/main/java/dev/streamoverlay/cache/AssetCache.java:32` — on-disk cache for downloaded compressed bytes (avatars in particular).

- **Key:** `SHA-256(url)` → `<hex>.bin`. URLs never become filenames (`AssetCache.java:132`).
- **Hit:** bytes returned and file mtime refreshed for LRU (`AssetCache.java:52`).
- **Miss:** `Optional.empty()` — caller fetches remotely.
- **Put:** atomic write via `.tmp` + `REPLACE_EXISTING` (`AssetCache.java:70`).
- **Eviction** (`evict():83`): runs after every `put()`, never on the render thread.
  1. Drop entries older than `cache.maxAgeDays`.
  2. Sort remaining by mtime (oldest first).
  3. Evict LRU until **both** `cache.maxDiskBytes` (default 256 MiB) **and** `cache.maxEntries` (default 1000) are satisfied.
- Single entries larger than `maxDiskBytes` are not cached at all (`AssetCache.java:62`).
- Disabled entirely when `cache.enabled: false` — every `get()` is a miss.

```
.minecraf/config/streamoverlay/cache/images/
  a3f9….bin
  71c2….bin
```

### Memory Cache — GPU Textures

Managed by `MinecraftMediaBackend` / `OverlayManager`:

- Cap is `cache.maxMemoryTextures` (default 64).
- An avatar may be on disk while its texture has already been released — the two budgets are independent.
- Textures are released on `DISPOSED` and on `clear()`.

### Tuning

| Goal | Knob | Effect |
|------|------|--------|
| Faster avatar re-use, more disk | `cache.maxDiskBytes` ↑, `maxEntries` ↑ | Fewer remote fetches, more disk. |
| Lower disk footprint | `cache.maxAgeDays` ↓, `maxDiskBytes` ↓ | More fetches, fresher entries. |
| Lower VRAM | `cache.maxMemoryTextures` ↓ | More texture re-uploads, lower idle GPU. |
| Tighter image limits | `media.maxImagePixels` / `maxImageWidth/Height` ↓ | Rejects larger images earlier, saves decode time. |

## Handling Untrusted Input

All URLs and REST payloads are untrusted:

- `MAX_URL_LENGTH` is 2048 (`UrlPolicy.java:20`); longer → `PolicyException` → `400`.
- Schemes outside `http`/`https` are rejected (blocks `file:`, `jar:`, `data:`, `javascript:`, `ftp:`).
- Allow-list: when `allowedHosts` is non-empty, every URL (and every redirect target) must match an entry — exact or `.example.com` subdomain (`UrlPolicy.java:100`).
- Destination addresses are resolved and checked: loopback, link-local (covers `169.254.169.254` cloud metadata), site-local/RFC1918, CGNAT `100.64/10`, `192.0.0/24` IETF assignments, `fc00::/7` ULA, wildcard, and multicast are all blocked (`UrlPolicy.java:140`).

See [Security](security.md) for the full model.
