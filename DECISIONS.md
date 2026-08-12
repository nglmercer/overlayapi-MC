# Architecture Decision Record Summary

## ADR-001 — No embedded browser

**Status:** Accepted

**Decision:** Do not use Chromium, CEF, MCEF, WebView, HTML, CSS, or JavaScript.

**Reason:** Product only needs images, short videos, sounds, and HUD composition. A browser adds substantial runtime and attack surface without providing required value.

## ADR-002 — Fabric 26.2 first

**Status:** Accepted

**Decision:** Build the first supported target on Minecraft Java 26.2 + Fabric.

**Reason:** Current Fabric tooling supports 26.2 and the user prefers current versions. Backports are secondary.

## ADR-003 — Backend-neutral media layer

**Status:** Accepted

**Decision:** Core application code depends on `MediaBackend` interfaces, not WATERMeDIA or FFmpeg classes.

**Reason:** Multimedia implementation can change for licensing, compatibility, performance, or platform reasons.

## ADR-004 — WATERMeDIA is optional/candidate

**Status:** Accepted

**Decision:** WATERMeDIA v3 may be used for a prototype adapter but is not mandatory.

**Reason:** It matches the technical problem and documents 26.x/Vulkan integration, but its current license restricts commercial use. The project must remain replaceable.

## ADR-005 — Native/lightweight image path

**Status:** Accepted

**Decision:** Static images/profile pictures use a native image path and Minecraft texture, not the video backend, unless implementation evidence shows a clear reason otherwise.

**Reason:** Avoid decoder overhead for simple assets.

## ADR-006 — Localhost REST server

**Status:** Accepted

**Decision:** API binds to loopback by default and requires a bearer token.

**Reason:** The intended controller runs locally; exposing network control by default is unnecessary risk.

## ADR-007 — HTTP handlers do not touch Minecraft state

**Status:** Accepted

**Decision:** HTTP handlers validate and enqueue immutable commands only.

**Reason:** Minecraft rendering/client state has strict thread ownership. This boundary prevents race conditions and crashes.

## ADR-008 — Blaze3D-compatible rendering

**Status:** Accepted

**Decision:** Overlay rendering uses Minecraft-supported rendering abstractions; raw OpenGL assumptions are isolated/avoided.

**Reason:** Minecraft 26.2 has optional Vulkan rendering, and Fabric explicitly warns against raw OpenGL use.

## ADR-009 — Controlled asset paths

**Status:** Accepted

**Decision:** REST requests may reference logical paths inside a configured asset root, never arbitrary local OS paths.

**Reason:** Reduces path traversal and arbitrary file access risk.

## ADR-010 — Bounded everything

**Status:** Accepted

**Decision:** Queues, downloads, dimensions, active decoders, cache size, and request sizes are all bounded.

**Reason:** The mod runs inside a game under live-stream load; unbounded external input must not consume arbitrary memory/CPU/GPU.

## ADR-011 — Build without mappings (Minecraft 26.1+)

**Status:** Accepted — recorded 2026-08-12 during implementation

**Decision:** The Gradle build uses the `net.fabricmc.fabric-loom` plugin id, declares no `mappings` dependency, and depends on Fabric Loader/API through plain `implementation` rather than `modImplementation`.

**Reason:** Minecraft 26.1 and later ship unobfuscated with parameter names. Mojang publishes no `client_mappings` artifact for 26.2 (verified against `piston-meta.mojang.com`), Fabric no longer maintains Yarn for these versions, and `meta.fabricmc.net` returns the `0.0.0` intermediary placeholder. The old `fabric-loom` plugin id fails outright with `Failed to find official mojang mappings for 26.2`, and with nothing being remapped the `mod*` configurations do not exist.

**Consequence:** `TECH_STACK.md`'s reference to "Mojang mappings / current Fabric-recommended mapping setup" resolves to *no mapping layer at all* for this version line. Anything back-porting to 1.21.x must switch to `net.fabricmc.fabric-loom-remap`.

## ADR-012 — GPU textures are not shared between elements

**Status:** Accepted

**Decision:** The disk cache deduplicates *downloads*; each overlay element still gets its own texture upload. There is no shared, reference-counted texture cache.

**Reason:** Sharing a GPU handle across elements with independent asynchronous lifecycles needs reference counting spanning load, cancel, failure and shutdown paths. The failure mode is a use-after-free on a GPU resource — a crash, not a glitch. Re-uploading a 96x96 avatar costs a fraction of a millisecond, while the expensive part, the network fetch, is already removed by the byte cache.

**Revisit if:** profiling shows texture upload rather than decode or download dominating alert startup, or if large full-screen overlays become common.

## ADR-013 — Alert sounds play through the game's existing OpenAL library

**Status:** Accepted

**Decision:** Two accessor mixins (`SoundManagerAccessor`, `SoundEngineAccessor`) reach the `Library` the game already initialised, and alert sounds are played on a channel borrowed from it. Sounds must be Ogg Vorbis.

**Reason:** User-supplied files in the config directory are not registered sound events, so the normal `SoundInstance` path cannot address them without a synthetic resource pack. Constructing a second `Library` would open another audio device. Borrowing a channel reuses the decoder (`JOrbisAudioStream`) and the device the game already owns, and the channel is released as soon as the alert ends.

**Consequence:** Two mixins into client-only classes. Non-Ogg audio is rejected with a clear error rather than silently failing.

## ADR-014 — Video is deferred, not stubbed into the domain

**Status:** Accepted

**Decision:** `MediaBackend`, `VideoHandle` and `VideoElement` are implemented and tested, but no shipping backend reports `supportsVideo()`. `ElementFactory` rejects video elements with a clear message.

**Reason:** WATERMeDIA v3's PolyForm Strict license is a release gate that must be cleared before the dependency enters the build, and its v3 API is still moving. Building the seam without the implementation keeps the alert/overlay/lifecycle code honest — it is exercised by the fake backend in tests — while leaving the licensing decision open. Reinforces ADR-004.
