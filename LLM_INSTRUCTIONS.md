# LLM Implementation Instructions

## Role

Act as a senior Java/Fabric engineer implementing a production-minded streaming overlay client mod.

The product is intentionally narrow. Resist adding generic browser/UI-platform functionality.

## Product behavior

An external stream automation process should be able to send a local HTTP request such as:

```json
{
  "template": "new_follower",
  "eventId": "evt_123",
  "variables": {
    "username": "Alex",
    "avatarUrl": "https://cdn.example/avatar.webp"
  }
}
```

The mod should immediately schedule a local alert that can combine:

- a cached/downloaded profile picture;
- a local or approved remote short video/animated media asset;
- a local or approved remote sound;
- positioning/size/opacity/z-order metadata.

After the alert duration or media completion, transient resources must be released.

## Required architecture boundaries

The implementation must preserve these boundaries:

```text
HTTP adapter
    -> validation/auth
    -> immutable command DTO
    -> bounded command queue
    -> client-thread command executor
    -> AlertManager / OverlayManager
    -> MediaBackend abstraction
    -> Render adapter / Audio adapter
```

Never shortcut `HTTP adapter -> renderer`.

## Core interfaces to create early

Names may change to fit mappings/style, but equivalent responsibilities must exist:

```java
public interface MediaBackend extends AutoCloseable {
    ImageHandle loadImage(MediaSource source, ImageLoadOptions options);
    VideoHandle createVideo(MediaSource source, VideoOptions options);
    AudioHandle createAudio(MediaSource source, AudioOptions options);
    BackendCapabilities capabilities();
}
```

```java
public interface OverlayElement extends AutoCloseable {
    String id();
    OverlayState state();
    void tick(long nowNanos);
    void render(OverlayRenderContext context);
}
```

```java
public interface ClientCommand {
    void execute(ClientCommandContext context);
}
```

Backend-specific handles may wrap WATERMeDIA, JavaCPP/FFmpeg, Minecraft texture objects, or the Minecraft sound system. The rest of the application must not care which implementation is active.

## Preferred media split

Use the cheapest path that satisfies the media type:

- **static images/profile pictures:** native image decode + Minecraft GPU texture;
- **short simple sounds already in an appropriate Minecraft-supported asset format:** Minecraft sound engine where practical;
- **video / video-with-audio / broader codecs:** pluggable multimedia backend;
- **animated image formats:** either native animated decoder or treat as video through the multimedia backend, depending on measured cost.

Do not decode all images through FFmpeg if a cheaper image path is available.

## Threading rules

HTTP/network/decode work and rendering work have different ownership.

- HTTP handlers: parse, authenticate, validate, enqueue, return.
- Downloader: background executor with strict concurrency limits.
- Media decoder: backend-owned worker threads when supported.
- Minecraft client mutations: Minecraft client thread.
- GPU resource creation/upload: only through APIs and thread contexts documented as safe.
- Never `join()` long-running media/network futures on the render thread.

Use bounded queues. Backpressure is preferable to unbounded memory growth.

## Failure behavior

A bad alert must not crash Minecraft.

Expected failures include:

- DNS/network timeout;
- 404/403;
- oversized image;
- unsupported codec;
- malformed JSON;
- invalid anchor/coordinates;
- duplicate event ID;
- media backend unavailable;
- GPU upload failure;
- shutdown while media is loading.

Convert these to explicit error states and structured logs. API responses should be deterministic.

## Implementation sequence

Do not begin with video. Build vertical slices:

1. HTTP health endpoint.
2. Command queue to Minecraft thread.
3. Solid-color/debug rectangle overlay.
4. Local static image overlay.
5. Remote profile image + cache.
6. Local sound.
7. Alert template orchestration.
8. Video backend.
9. Video audio synchronization.
10. Remote media policy/security.
11. Configuration screen/editor if required.
12. Performance hardening.

See `IMPLEMENTATION_PLAN.md` and `TASKS.md`.
