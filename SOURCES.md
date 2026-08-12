# Verified Sources and Research Notes

Last verified: **2026-08-12**.

This file exists so a coding LLM can distinguish verified current facts from architectural proposals.

## Fabric 26.2

### Fabric developer version selector

https://fabricmc.net/develop/

Verified values shown for Minecraft 26.2:

```properties
minecraft_version=26.2
loader_version=0.19.3
loom_version=1.17-SNAPSHOT
fabric_api_version=0.154.2+26.2
```

### Fabric 26.2 announcement

https://fabricmc.net/2026/06/15/262.html

Notes:

- recommends Loom 1.17 for 26.2;
- states Gradle 9.5.1 at time of publication;
- says players should install latest stable Fabric Loader, listed as 0.19.3 when crawled.

### Fabric setup documentation

https://docs.fabricmc.net/develop/getting-started/setting-up

Notes:

- 26.2 documentation line;
- development setup uses JDK 25.

### Fabric rendering concepts 26.2

https://docs.fabricmc.net/develop/rendering/basic-concepts

Important note:

- raw OpenGL is not supported for Minecraft 26.2 because of the optional Vulkan backend;
- use the Blaze3D abstraction layer.

### Fabric mapping migration

https://docs.fabricmc.net/develop/porting/mappings/

Notes:

- for 26.1 and above, Fabric documentation describes migration from Yarn to Mojang mappings.

### Fabric automated testing

https://docs.fabricmc.net/develop/automatic-testing

Notes:

- documents Fabric Loader JUnit and Minecraft GameTest approaches.

## WATERMeDIA v3

### Current v3 repository

https://github.com/WaterMediaTeam/watermedia-v3

Current README notes verified during research:

- multimedia engine for 3D environments including Vulkan/OpenGL;
- FFmpeg and custom decoders;
- companion binaries package;
- `MRL` / `MediaPlayer` basic usage;
- GL/Vulkan/audio engine concepts;
- a Minecraft 26.x Vulkan bridging discussion;
- PolyForm Strict License v1.0.0;
- repository states commercial usage requires contacting the maintainers.

Do not treat the README API example as permanent. v3 is evolving; inspect the exact pinned source when implementing.

### WATERMeDIA 3.0.0.23 on Modrinth

https://modrinth.com/mod/watermedia/version/3.0.0.23

Verified as a 26.1.2–26.2 Fabric build at research time.

### WATERMeDIA binaries

https://modrinth.com/project/4997XcoK

Described as a v3 companion dependency containing native multimedia binaries such as FFmpeg to avoid separate manual installation.

## FFmpeg

Official GitHub mirror:

https://github.com/FFmpeg/FFmpeg

FFmpeg provides libraries for codec decode/encode, container/protocol handling, filtering, resampling, and scaling. If a direct backend is implemented, review FFmpeg and binary distribution licensing carefully for the exact build/options used.

## Research discipline for future LLM work

Before changing version pins or backend integration:

1. verify official/current Fabric sources;
2. inspect the exact multimedia backend release/source;
3. verify licenses again;
4. do not assume APIs remembered from Minecraft 1.21 are still valid in 26.2;
5. update this file with date and source when decisions change.
