# Contributing

Human guide for contributing to StreamOverlay. The normative agent contract lives in [`AGENTS.md`](../AGENTS.md) — do not fork constraints.

## Where to Look

| Need | Read |
|------|------|
| Mission, hard constraints (1–15), LLM behavior, Definition of Done | `AGENTS.md` |
| Build, toolchain (26.2 unobfuscated), tests, troubleshooting | `development.md` |
| First run, install, verify API→HUD | `getting-started.md` |
| Full `config.json` reference | `configuration.md` |
| REST surface, auth, errors | `rest-api.md` |
| Alert spec, templates, lifecycle, dedup | `alerts-and-templates.md` |
| Anchors, layout, z-order | `rendering-and-layout.md` |
| Media, backends, cache | `media-and-cache.md` |
| Threat model, SSRF, tokens | `security.md` |
| Packages, data flow, state machines | `architecture.md` |

## Quick Rules (from `AGENTS.md`)

- Small, testable classes with explicit ownership — no giant singletons.
- Immutable DTOs/records for API inputs; validate before enqueueing.
- Fail closed for security config; never log bearer tokens.
- `REST thread → ClientCommandQueue → client/render thread` — handlers never touch GPU/Minecraft state (`src/main/java/dev/streamoverlay/api/RestServer.java:39`).
- Deterministic lifecycle `NEW -> LOADING -> READY -> PLAYING -> FINISHED/FAILED -> DISPOSED` (`src/main/java/dev/streamoverlay/overlay/OverlayState.java:13`).
- `MediaBackend` seam — no WATERMeDIA types in domain/API layers (`src/main/java/dev/streamoverlay/media/MediaBackend.java:10`).
- Add tests for any parser, state machine, coordinate transform, cache/queue/security rule.
- Update `docs/` + `examples/` when an endpoint, config key, lifecycle state, or decision changes.

## Done Means Done (`AGENTS.md:40`)

- compiles (`./gradlew build`), tests pass, resources disposed on success *and* failure, no blocking work on render thread, no REST handler touching GPU, input validation for new external inputs, docs/examples consistent.

## Toolchain Note

Minecraft 26.1+ is unobfuscated — use `net.fabricmc.fabric-loom` with no `mappings` and plain `implementation` (see `development.md` + `build.gradle:1`). Using `fabric-loom` fails with `Failed to find official mojang mappings for 26.2`.
