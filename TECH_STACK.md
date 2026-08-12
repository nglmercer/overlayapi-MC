# Technology Stack and Dependency Policy

## Verified Minecraft/Fabric baseline

As verified on 2026-08-12:

```properties
minecraft_version=26.2
loader_version=0.19.3
loom_version=1.17-SNAPSHOT
fabric_api_version=0.154.2+26.2
```

Fabric's 26.2 announcement recommends Loom 1.17 and reported Gradle 9.5.1 at publication time. Fabric's setup documentation for the 26.x development line uses JDK 25.

Minecraft 26.1+ development uses Mojang mappings rather than relying on Yarn as the old default workflow. Follow current Fabric 26.2 documentation when generating the project.

## Required stack

- Java 25
- Gradle wrapper
- Fabric Loader
- Fabric API
- Fabric Loom
- Mojang mappings / current Fabric-recommended mapping setup
- JSON library: prefer an already available/lightweight choice; do not pull a large web framework solely for JSON
- JDK `jdk.httpserver` for the first REST server implementation unless requirements outgrow it

## REST server choice

Start with the JDK embedded HTTP server (`com.sun.net.httpserver.HttpServer`) because the API is localhost-only and small.

Do not add Spring Boot.

A different embedded server may be introduced only if a concrete requirement appears, such as:

- WebSocket support;
- advanced routing/middleware needs;
- streaming request/response bodies;
- proven performance/maintainability issue.

## Multimedia backend policy

### WATERMeDIA v3 candidate

Current WATERMeDIA v3 documentation states that it provides multimedia loading/decoding/rendering, uses FFmpeg, and exposes OpenGL and Vulkan engine concepts. Version `3.0.0.23` is published for Minecraft 26.1.2–26.2.

However, its current repository declares PolyForm Strict and states that commercial usage is forbidden without contacting the maintainers for permission/license.

Therefore:

- keep WATERMeDIA behind `MediaBackend` / `VideoBackend` adapters;
- do not make its types part of REST DTOs, alert templates, or core domain objects;
- do not assume it can be used in a monetized/commercial distribution without license review;
- verify the current upstream API before implementing the adapter because v3 is evolving.

### Direct FFmpeg/JavaCPP fallback

A future backend may use JavaCPP bindings to FFmpeg. If implemented, isolate native lifecycle and keep the same application interfaces.

Do not implement direct FFmpeg first unless WATERMeDIA licensing or technical constraints block the prototype.

## Rendering rule for 26.2

Fabric's 26.2 rendering documentation warns that raw OpenGL is unsupported because Minecraft can run with an optional Vulkan backend.

Consequences:

- regular overlay rendering should use Minecraft/Blaze3D abstractions;
- texture ownership must be expressed through current Minecraft GPU abstractions;
- any multimedia library that exposes GL/Vulkan handles must be bridged inside a dedicated adapter;
- test both Minecraft rendering backends when feasible;
- never scatter `GL11`, `glBindTexture`, or equivalent raw GL calls across the application.

## Dependency minimization

Before adding a dependency, the LLM must answer:

1. What capability is missing from the JDK/Fabric/Minecraft?
2. Is the dependency active while idle?
3. Does it add native binaries?
4. What is its license?
5. Can it be isolated behind an interface?
6. What happens if it is absent or fails to initialize?

Prefer fewer dependencies for the live-streaming use case.
