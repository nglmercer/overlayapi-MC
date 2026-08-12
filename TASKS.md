# Task Backlog

Use this as the coding-agent execution queue. Check items only when code + tests + docs are complete.

**Status as of 2026-08-12:** milestones 0-5 and 8 are implemented and covered by 83 passing unit
tests; the video backend exists as an interface plus an unwired adapter seam (see
`media/watermedia/WaterMediaBackend.java`). Unchecked items below are genuinely outstanding.
Everything requiring a running client — GUI scale changes, resize, resource reload, world
disconnect, OpenGL vs. Vulkan — is unchecked because it needs manual verification, not because
the code is missing.

## Bootstrap

- [x] Create Fabric 26.2 project using current official template/setup.
- [x] Configure JDK 25 toolchain.
- [x] Pin Fabric Loader/API/Loom versions intentionally.
- [x] Add base mod/client entry points.
- [x] Add structured logging conventions.
- [x] Create config root and default config loader.

## REST/API

- [x] Implement localhost `HttpServer` lifecycle.
- [x] Implement bearer token generation/storage.
- [x] Implement authentication filter.
- [x] Implement JSON codec.
- [x] Implement request size limit.
- [x] Implement common error envelope.
- [x] Implement `/v1/health`.
- [x] Implement `/v1/status`.
- [x] Implement `POST /v1/alerts/play`.
- [x] Implement `POST /v1/alerts`.
- [x] Implement cancellation endpoint.
- [x] Implement alert status endpoint.
- [x] Add API tests.

## Threading

- [x] Implement bounded `ClientCommandQueue`.
- [x] Marshal commands to Minecraft client ownership correctly.
- [x] Reject/handle queue saturation.
- [x] Add shutdown semantics.
- [x] Add concurrency tests.

## Layout/rendering

- [x] Implement `Anchor`.
- [x] Implement centralized coordinate transform.
- [x] Implement `OverlayLayout` validation.
- [x] Implement z-order.
- [x] Implement opacity.
- [x] Implement debug overlay.
- [x] Verify current Fabric 26.2 HUD/render hook.
- [ ] Verify GUI scale and resize behavior.

## Images

- [x] Implement controlled local image source.
- [x] Implement HTTPS downloader.
- [x] Implement redirect validation.
- [x] Implement size/time limits.
- [x] Implement image dimension/pixel limit.
- [x] Implement safe decode.
- [x] Implement GPU texture handle lifecycle.
- [ ] Implement memory cache.
- [x] Implement disk cache.
- [x] Add cache eviction tests.

## Audio

- [x] Implement local audio asset source.
- [x] Implement playback handle.
- [x] Implement volume.
- [x] Implement stop/cancel.
- [ ] Verify cleanup on world leave/shutdown.

## Templates/alerts

- [x] Implement template repository.
- [x] Implement typed variables.
- [x] Implement `AlertInstance` state machine.
- [x] Implement event ID dedupe.
- [x] Implement playback queue policy.
- [x] Implement multi-element start/finish orchestration.
- [x] Add lifecycle tests.

## Video backend

- [x] Define `MediaBackend` and capabilities.
- [ ] Implement fake video backend for tests.
- [ ] Decide prototype backend after license/API verification.
- [ ] Implement real video adapter.
- [ ] Implement frame/texture lifecycle.
- [ ] Implement audio synchronization path.
- [ ] Implement cancellation during load/play.
- [ ] Implement decoder teardown.
- [ ] Verify transparent video capability if required.

## Security

- [x] Implement URL scheme policy.
- [x] Implement optional domain allowlist.
- [x] Implement SSRF/private-network policy for remote URLs.
- [x] Implement logical asset path normalization.
- [x] Block traversal/absolute paths.
- [ ] Implement max active overlays/videos/downloads. *(alerts and downloads are bounded; `maxConcurrentVideos` has nothing to enforce until a video backend exists)*
- [x] Redact secrets from logs.
- [x] Add security tests.

## Backend compatibility

- [ ] Test Minecraft OpenGL renderer.
- [ ] Test Minecraft Vulkan renderer.
- [ ] Test fullscreen/window resize.
- [ ] Test resource reload.
- [ ] Test world disconnect/reconnect.

## Release

- [ ] Produce dependency/license inventory.
- [ ] Confirm WATERMeDIA licensing if used.
- [x] Document installation.
- [x] Document example `curl` integration.
- [ ] Run performance scenarios.
- [ ] Run acceptance checklist.
