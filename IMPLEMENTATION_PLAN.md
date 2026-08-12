# Implementation Plan

## Milestone 0 — Project bootstrap

Deliverables:

- Fabric 26.2 project compiles on JDK 25;
- current recommended mappings/setup;
- logging;
- config directory creation;
- no multimedia dependency yet.

Exit criteria: development client launches with the mod loaded.

## Milestone 1 — Thread-safe REST control skeleton

Deliverables:

- embedded localhost HTTP server;
- token auth;
- `/v1/health` and `/v1/status`;
- bounded `ClientCommandQueue`;
- command dispatch onto Minecraft client thread;
- graceful HTTP shutdown.

Exit criteria: authenticated request can enqueue a no-op/debug command without touching Minecraft state from the HTTP thread.

## Milestone 2 — Overlay renderer

Deliverables:

- overlay layout model;
- anchor calculations;
- z-order;
- debug rectangle or built-in texture rendering;
- lifecycle and cleanup.

Exit criteria: REST command can show/hide a debug overlay reliably across GUI scales.

## Milestone 3 — Static images and avatar cache

Deliverables:

- controlled local image asset path;
- HTTPS image downloader;
- size/dimension/time limits;
- image decode;
- texture upload;
- memory/disk cache;
- cache cleanup.

Exit criteria: repeated avatar URL avoids redundant download and displays correctly.

## Milestone 4 — Audio

Deliverables:

- local sound playback;
- volume handling;
- stop/cancel;
- lifecycle integration.

Exit criteria: alert cancellation stops audio and releases resources.

## Milestone 5 — Templates and alert orchestration

Deliverables:

- JSON alert templates;
- typed variables;
- `POST /v1/alerts/play`;
- event ID deduplication;
- playback queue policy;
- cancellation.

Exit criteria: follower template combines avatar + sound + visual asset.

## Milestone 6 — Video backend abstraction

Deliverables:

- `MediaBackend`/`VideoBackend` interfaces finalized;
- fake/test backend;
- selected real backend adapter;
- decoder/frame lifecycle;
- video texture rendering;
- audio track support or clear split.

If WATERMeDIA is selected for the prototype, verify its exact current API and licensing before implementation/distribution.

Exit criteria: local short clip plays and cleans up with no browser runtime.

## Milestone 7 — Vulkan/OpenGL hardening

Deliverables:

- current Minecraft 26.2 supported render bridge;
- OpenGL backend test;
- Vulkan backend test;
- resize/fullscreen/resource reload tests.

Exit criteria: no raw-GL-only assumptions leak into the app/domain layer.

## Milestone 8 — Security hardening

Deliverables:

- URL/SSRF policy;
- path traversal tests;
- request limits;
- media limits;
- queue backpressure;
- token regeneration;
- redacted logging.

Exit criteria: abuse cases are rejected before expensive work.

## Milestone 9 — Performance and release readiness

Deliverables:

- idle/active profiling;
- burst tests;
- cache metrics;
- native resource leak checks;
- installation documentation;
- dependency/license inventory.

Exit criteria: acceptance criteria in `ACCEPTANCE_CRITERIA.md` pass.
