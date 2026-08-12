# Media Pipeline

## Principle

Use the lightest decoder/render path for each media type.

## Images and profile pictures

Pipeline:

```text
HTTPS URL or local controlled asset
 -> policy validation
 -> bounded download
 -> content/type sniff + decode
 -> dimension validation
 -> optional scale/downsample
 -> cache
 -> Minecraft GPU texture
 -> overlay render
```

### Remote image rules

- HTTPS by default.
- Reject oversized response bodies before decode.
- Reject excessive decoded dimensions/pixel count.
- Apply connection/read timeouts.
- Limit redirects.
- Validate each redirect target.
- Do not trust only the filename extension or `Content-Type` header.
- Cache using a stable key such as normalized URL plus relevant transformation parameters.

### Cache

The cache should have both memory and disk policies.

Suggested model:

```text
memory texture cache: small LRU by estimated GPU bytes
disk compressed cache: bounded LRU by file bytes and age
```

A cached compressed image and its GPU texture are separate resources with separate lifecycles.

## Audio

Preferred paths:

1. Use Minecraft's sound system for local, prepared assets when practical.
2. Use the multimedia backend for formats/video-audio tracks not handled conveniently by the native asset path.

Requirements:

- per-alert volume;
- global mod volume;
- cancellation/stop;
- deterministic release;
- no indefinite decoder threads after completion.

## Video

Pipeline:

```text
controlled local asset / approved remote media
 -> media backend
 -> decode worker
 -> frame timing
 -> GPU upload/texture handle
 -> Minecraft HUD composition

                  +-> decoded audio -> audio output
```

### Video goals

Optimize for short alert clips, not cinema playback.

Prefer:

- bounded resolution;
- bounded duration;
- one or a very small number of simultaneous decoders;
- fast startup;
- early disposal.

### Transparency

Transparent overlay video is desirable, but it is a capability to verify, not assume.

If the selected backend and codec path reliably expose alpha, preserve premultiplied/non-premultiplied semantics consistently in the renderer. Add a visual test asset to catch dark/bright halos around transparent edges.

If alpha video is unreliable, support a fallback such as image sequence/animated image or a chroma-free precomposed rectangular clip according to product needs.

## WATERMeDIA adapter notes

Current WATERMeDIA v3 documentation describes an `MRL`, a `MediaPlayer`, and graphics/audio engines. It also documents separate GL and Vulkan engine concepts and a Minecraft 26.x Vulkan bridge approach.

Do not copy the upstream example blindly. Before coding:

1. inspect the exact version source used by the build;
2. confirm package/class/method names;
3. confirm threading expectations;
4. confirm texture-handle semantics;
5. confirm disposal lifecycle;
6. test OpenGL and Vulkan Minecraft backends separately.

Wrap all of this inside `media.watermedia`.

## Fallback backend

If WATERMeDIA cannot be used because of license, compatibility, or reliability, implement an alternative behind the same interfaces. Direct JavaCPP/FFmpeg is a candidate, but requires explicit work for demux/decode, frame timing, audio sync, pixel conversion, GPU upload, native packaging, and cleanup.

## No-browser rule

Do not solve codec or layout problems by introducing a WebView. The product requirement is a native lightweight media compositor.
