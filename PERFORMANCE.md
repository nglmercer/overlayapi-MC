# Performance Budget and Strategy

## Goal

The mod runs while Minecraft and streaming software are already consuming CPU/GPU resources. Idle overhead matters as much as peak performance.

## Idle-state target

When no alert is playing:

- no active video decoder;
- no browser/runtime processes;
- no polling loop performing network I/O;
- no continuous texture upload;
- no unnecessary high-frequency allocations;
- only the REST listener, small caches, and lightweight state should remain.

## Active alert target

Typical design target:

```text
1 short video + audio
1 profile picture
0-3 additional static overlay textures
```

The implementation may support more, but must enforce configurable caps.

## Recommended limits

Initial defaults to benchmark, not promises:

- max 2 simultaneous video decoders;
- max video 1920x1080, with templates normally much smaller;
- max 4 concurrent remote downloads;
- 256 MiB disk image cache;
- bounded in-memory texture cache based on estimated bytes;
- alert queue 32;
- client command queue bounded separately.

## Allocation policy

Avoid per-frame allocation in hot render loops.

Reuse:

- layout calculations where screen dimensions are unchanged;
- vertex/state objects where API permits;
- decoded frame buffers according to backend contract;
- immutable snapshots.

Do not pool objects blindly; measure first.

## Image optimization

Profile pictures are usually small. Downsample overly large source images before GPU upload if a safe decoder path supports it.

A 4096x4096 avatar should not become a full-size GPU texture merely to render at 96x96.

## Video lifecycle

Recommended:

```text
alert accepted
 -> preload metadata/decoder as late as practical but before visible start
 -> play
 -> stop on finish/cancel
 -> release decoder/audio/texture resources
```

Do not retain every previously played clip as a live decoder. Local media files may remain in OS/file cache naturally; only retain explicit prepared resources if profiling proves it worthwhile.

## Instrumentation

Expose a small diagnostics snapshot:

- active alerts;
- active image textures;
- estimated image GPU bytes;
- disk cache bytes/entries;
- active video decoders;
- queued alerts;
- dropped/rejected alerts;
- download count/failures;
- average media preparation latency if inexpensive to measure.

Do not expose secrets or sensitive URLs by default.

## Benchmark scenarios

1. Idle for 10 minutes.
2. 100 profile-picture-only alerts over time.
3. Repeated same avatar to verify cache hit behavior.
4. Burst of 50 incoming events to test backpressure.
5. 1080p video alert.
6. Two overlapping video alerts.
7. Cancel video during startup.
8. GUI scale/resolution changes during playback.
9. OpenGL backend.
10. Vulkan backend.
