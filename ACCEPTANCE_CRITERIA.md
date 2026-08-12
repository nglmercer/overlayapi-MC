# Acceptance Criteria

## Build/runtime

- [ ] Project builds with JDK 25.
- [ ] Minecraft Java 26.2 development client launches with Fabric.
- [ ] No Chromium/CEF/WebView runtime is present.
- [ ] No browser process is spawned.

## API

- [ ] API binds to `127.0.0.1` by default.
- [ ] Authentication is required for state-changing endpoints.
- [ ] Invalid JSON returns a bounded deterministic error.
- [ ] Oversized requests are rejected.
- [ ] HTTP threads never directly manipulate Minecraft/GPU state.
- [ ] Queue saturation produces a controlled response, not unbounded growth.

## Images

- [ ] HTTPS profile picture can be displayed.
- [ ] Repeated URL uses cache.
- [ ] Oversized download is rejected.
- [ ] Excessive decoded dimensions are rejected.
- [ ] Texture is released after no longer needed according to cache policy.

## Audio

- [ ] Local alert sound plays.
- [ ] Volume works.
- [ ] Cancel stops sound promptly.
- [ ] Audio resources are released.

## Video

- [ ] Short local video plays as HUD overlay.
- [ ] Video does not require Chromium.
- [ ] Cancel during load is safe.
- [ ] Cancel during playback is safe.
- [ ] Natural completion releases decoder resources.
- [ ] Unsupported media fails without crashing Minecraft.

## Layout

- [ ] All supported anchors behave correctly.
- [ ] GUI scale changes preserve intended placement.
- [ ] z-order is deterministic.
- [ ] opacity works.
- [ ] resize/fullscreen does not leave stale resources.

## Alert orchestration

- [ ] Template can combine avatar + video + sound.
- [ ] Duplicate event ID does not unintentionally replay within dedupe window.
- [ ] Burst behavior follows documented queue policy.
- [ ] Alert cleanup is idempotent.

## Security

- [ ] Path traversal is rejected.
- [ ] Arbitrary absolute local paths are rejected from REST input.
- [ ] Disallowed URL schemes are rejected.
- [ ] Bearer token is never logged.
- [ ] Resource limits are enforced before expensive work when possible.

## Rendering compatibility

- [ ] No ordinary application code depends on raw OpenGL-only rendering.
- [ ] OpenGL Minecraft backend is tested.
- [ ] Vulkan Minecraft backend is tested or explicitly marked unsupported with a documented blocker.

## Release/legal

- [ ] Dependency licenses are inventoried.
- [ ] If WATERMeDIA is distributed/used, intended usage is consistent with its current license or separate permission has been obtained.
