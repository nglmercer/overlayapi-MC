# AGENTS.md

> **Canonical agent contract.** Human-facing docs are in [`docs/`](docs/) — [`README.md`](README.md) is the index. Keep normative constraints and Definition of Done here; human guidance lives in [`docs/contributing.md`](docs/contributing.md) and the other `docs/*.md` articles.

## Mission

Implement a lightweight Minecraft Java live-stream overlay mod. The mod receives commands over a local REST API and renders only media needed for stream alerts: images/profile pictures, animated image/video overlays, and audio.

## Hard constraints

1. **Do not use Chromium, CEF, MCEF, WebView, HTML, CSS, or JavaScript.**
2. Target **Minecraft Java 26.2 + Fabric** first.
3. Compile/develop with **JDK 25**.
4. Do not call raw OpenGL APIs from ordinary mod code. Minecraft 26.2 has an optional Vulkan backend; rendering must go through Minecraft/Blaze3D abstractions, or through a backend adapter whose compatibility is explicitly isolated and tested.
5. The REST server must bind to `127.0.0.1` by default.
6. REST request threads must never mutate Minecraft rendering state directly.
7. All Minecraft/client/GPU mutations must be marshalled onto the appropriate Minecraft/render thread.
8. Every media resource must have a deterministic lifecycle: `NEW -> LOADING -> READY -> PLAYING -> FINISHED/FAILED -> DISPOSED`.
9. Video decoders must not stay alive after an alert completes unless explicitly configured for reuse.
10. Cache profile images with strict byte/dimension/count limits.
11. Treat all URLs and REST payloads as untrusted input.
12. Do not expose arbitrary code execution, arbitrary JavaScript, arbitrary file paths, shell commands, or unrestricted `file://` access.
13. Do not make WATERMeDIA classes leak into core domain/API layers. Use the `MediaBackend` abstraction.
14. Before shipping or monetizing a build that uses WATERMeDIA, verify its current license and obtain any permission required for the intended use.
15. Keep the mod client-side for v1. Do not implement multiplayer broadcast/server orchestration unless separately requested.

## Coding behavior for an LLM

- Prefer small, testable classes with explicit ownership.
- Avoid giant singleton managers.
- Prefer immutable DTOs/records for API inputs.
- Validate before enqueueing commands.
- Fail closed for security-sensitive configuration.
- Use structured logging; never log bearer tokens.
- Add tests whenever a parser, state machine, coordinate transform, cache rule, queue rule, or security rule is introduced.
- Update documentation when an endpoint, configuration key, lifecycle state, or architectural decision changes.
- If an external library API is uncertain, inspect its current source/docs rather than inventing methods.
- If Minecraft 26.2 mappings/API names differ from memory, use current official Fabric/Mojang mappings and adapt the implementation; do not force old 1.21-era names.

## Definition of done for each code change

A change is not complete until:

- it compiles;
- relevant automated tests pass;
- resources are disposed on failure as well as success;
- no blocking network/media work runs on the render thread;
- no REST handler directly touches GPU/Minecraft state;
- input validation exists for new external inputs;
- documentation and examples remain consistent.
