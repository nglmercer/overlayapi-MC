# Troubleshooting Guide for the Coding LLM

## Mod launches but REST requests fail

Check:

- server bound successfully;
- port not occupied;
- token header exactly uses `Bearer`;
- request body limit not exceeded;
- REST executor not shut down;
- errors are visible in structured logs without printing token.

## REST request succeeds but overlay does not appear

Trace the boundary sequence:

```text
HTTP accepted
 -> command enqueued
 -> command drained on client thread
 -> alert created
 -> element state READY/PLAYING
 -> texture handle valid
 -> element included in render snapshot
 -> layout coordinates inside viewport
```

Do not patch around the issue by calling renderer code from the HTTP thread.

## Image downloads but cannot render

Check separately:

1. compressed bytes valid;
2. decoded dimensions valid;
3. decode output format;
4. texture creation on correct thread/context;
5. texture registration/handle lifetime;
6. z-order/opacity/layout.

## Video is black

Check:

- backend reports a decoded frame;
- pixel/texture format matches bridge;
- frame handle remains alive until sampled;
- correct render backend adapter selected;
- OpenGL/Vulkan specific bridge behavior;
- alpha/blend settings;
- decoder is not disposed too early.

## Video works on OpenGL but not Vulkan

Treat this as an adapter problem, not permission to disable architecture boundaries.

- verify current Minecraft 26.2 backend APIs/mappings;
- inspect chosen media backend's Vulkan contract;
- confirm device/queue synchronization requirements;
- confirm resource retirement after GPU fences;
- keep Vulkan-specific code isolated.

## Memory rises after many alerts

Look for:

- undisposed video player/native handles;
- GPU textures retained by cache or registry;
- download futures retaining byte arrays;
- alert instances left in manager maps;
- disk cache metadata retaining stale entries;
- unbounded queues;
- executor tasks retaining large media objects.

Add counters before guessing.

## Minecraft freezes during alert

Search for blocking work on client/render thread:

- HTTP calls;
- image decode;
- file reads;
- `Future.get/join`;
- media initialization;
- cache eviction;
- native decoder shutdown waiting synchronously.

Move blocking work to bounded background executors while preserving safe GPU handoff.

## Upstream method/class does not exist

Do not invent a replacement name. Inspect the exact pinned version source and current Fabric 26.2 mappings/documentation. Update adapter code and, if architecture assumptions changed, update `DECISIONS.md` and `SOURCES.md`.
