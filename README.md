# Minecraft Stream Overlay Mod — LLM Documentation Pack

This directory holds both the implementation brief and the mod itself: a lightweight Minecraft Java client mod for live-stream overlays.

## Project in one sentence

Build a **client-side Fabric mod for Minecraft Java 26.2** that exposes a small **local REST API** and can show **profile pictures, static/animated images, short video clips, and sounds** as configurable HUD overlays — **without Chromium, WebView, HTML, CSS, or JavaScript**.

## Primary design goal

Optimize for a live-streaming workload:

- low idle CPU usage;
- bounded GPU uploads;
- low memory retention;
- fast alert startup;
- predictable cleanup after media ends;
- safe remote-control surface;
- no browser runtime.

## Start here

A coding LLM should read these files in this order:

0. `BUILDING.md` (how to build and run what is already here)
1. `AGENTS.md`
2. `LLM_INSTRUCTIONS.md`
3. `PRODUCT_REQUIREMENTS.md`
4. `ARCHITECTURE.md`
5. `TECH_STACK.md`
6. `REST_API.md`
7. `MEDIA_PIPELINE.md`
8. `RENDERING.md`
9. `CONFIGURATION.md`
10. `SECURITY.md`
11. `PERFORMANCE.md`
12. `TESTING.md`
13. `IMPLEMENTATION_PLAN.md`
14. `TASKS.md`
15. `ACCEPTANCE_CRITERIA.md`
16. `DECISIONS.md`
17. `SOURCES.md`

## Current verified baseline

Verified on **2026-08-12**:

- Minecraft Java target: `26.2`
- Fabric Loader: `0.19.3`
- Fabric Loom: `1.17-SNAPSHOT`
- Fabric API: `0.154.2+26.2`
- Java/JDK: `25`
- Gradle baseline from Fabric's 26.2 announcement: `9.5.1` at publication time
- Minecraft 26.2 requires mods to use Minecraft/Blaze3D rendering abstractions rather than raw OpenGL if they want compatibility with the optional Vulkan backend.

WATERMeDIA v3 is a **candidate multimedia backend**, not an architectural requirement. Version `3.0.0.23` is available for 26.1.2–26.2, and its current repository documents FFmpeg-based multimedia plus OpenGL/Vulkan engines. Its current license is PolyForm Strict and explicitly restricts commercial usage without separate permission. Therefore the project **must use a backend abstraction and must not hard-wire business logic to WATERMeDIA**.

See `SOURCES.md` for verification links.

## Implementation status

The mod is implemented in this repository. See `BUILDING.md` to build, install and smoke-test it.

```text
build.gradle, settings.gradle, gradle.properties   Fabric 26.2 build
src/main/java/dev/streamoverlay/                   the mod
src/test/java/dev/streamoverlay/                   83 unit tests
examples/                                          starter config, templates, asset notes
```

Working today: the REST API (`/health`, `/status`, `/alerts`, `/alerts/play`,
`/alerts/{id}`, `/alerts/{id}/cancel`, `/debug/test-alert`), bearer auth, bounded
command hand-off to the client thread, anchored/z-ordered HUD rendering with opacity, solid debug
overlays, local and remote images with a bounded downloader and disk cache, Ogg alert sounds,
JSON templates with typed variables, event deduplication, alert queue policy, and the URL/SSRF
and asset-path policies.

Not implemented: video playback. `MediaBackend` and `VideoElement` exist and are exercised by the
lifecycle tests, but no backend reports `supportsVideo()`. `media/watermedia/WaterMediaBackend.java`
holds the seam and records why (see `DECISIONS.md`).

A note on the build itself: Minecraft 26.1+ ships unobfuscated and Mojang publishes no mappings
for it, so this project uses the `net.fabricmc.fabric-loom` plugin id with **no** `mappings`
dependency. `BUILDING.md` has the details.

## Non-goal

This is **not** an in-game web browser and must not become one. Do not add Chromium/MCEF unless the product requirements are explicitly changed.
