# Building and Running

## Requirements

- JDK 25 or newer (the build targets Java 25 bytecode, the baseline for Minecraft 26.x)
- No local Gradle install needed — use the wrapper

## Build

```bash
./gradlew build
```

Produces `build/libs/streamoverlay-0.1.0.jar` and runs the test suite.

```bash
./gradlew test          # unit tests only
./gradlew runClient     # development client with the mod loaded
```

## Toolchain notes for Minecraft 26.2

Minecraft 26.1 and newer ship **unobfuscated**, with parameter names, and Mojang no longer
publishes a `client_mappings` download. Fabric stopped maintaining Yarn from that version on.
Three consequences are baked into `build.gradle`:

| Old (≤ 1.21.x) | This project |
| --- | --- |
| `id 'fabric-loom'` | `id 'net.fabricmc.fabric-loom'` — the non-remapping plugin id |
| `mappings loom.officialMojangMappings()` | no `mappings` dependency at all |
| `modImplementation` | plain `implementation` (nothing is remapped) |

Using the old plugin id fails with `Failed to find official mojang mappings for 26.2`.

Verified against `meta.fabricmc.net`, `maven.fabricmc.net` and `piston-meta.mojang.com` on
2026-08-12:

```properties
minecraft_version=26.2
loader_version=0.19.3
loom_version=1.17.19
fabric_api_version=0.157.0+26.2
```

## Installing

1. Install Fabric Loader 0.19.3+ for Minecraft 26.2.
2. Drop `streamoverlay-0.1.0.jar` and Fabric API into `.minecraft/mods/`.
3. Start the game once. The mod creates:

```text
.minecraft/config/streamoverlay/
  config.json     defaults, see examples/config.json
  token.txt       generated bearer token, owner-readable only
  templates/      your alert templates
  assets/         your images and .ogg sounds
  cache/images/   downloaded avatars
```

4. Copy the contents of `examples/templates/` into `templates/` to get started.

## First check

```bash
export STREAM_OVERLAY_TOKEN=$(cat ~/.minecraft/config/streamoverlay/token.txt)

curl http://127.0.0.1:8765/v1/health

curl -X POST -H "Authorization: Bearer $STREAM_OVERLAY_TOKEN" \
  http://127.0.0.1:8765/v1/debug/test-alert

curl -X POST -H "Authorization: Bearer $STREAM_OVERLAY_TOKEN" \
  http://127.0.0.1:8765/v1/debug/test-image
```

`debug/test-alert` draws a plain magenta rectangle for three seconds. It touches no files, no
network and no media backend. `debug/test-image` draws a 64x64 checkerboard generated in memory
and checks Minecraft texture registration and the textured HUD blit path. Both are asynchronous;
poll the returned alert ID to see a build or media failure. See `README.md` for supported media
formats and examples.

## Where the token lives

`token.txt` is generated with `SecureRandom` on first run and set to owner-only permissions where
the filesystem supports it. It is never logged, never returned by `/v1/status`, and never accepted
in a query parameter. Deleting the file makes the mod generate a new one on next start, which
invalidates any integration still using the old value.
