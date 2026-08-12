# Architecture

## Context diagram

```text
Streamer.bot / Node / Python / companion app
                    |
                    | HTTP on localhost
                    v
+--------------------------------------------------+
| Minecraft Stream Overlay Mod                     |
|                                                  |
|  REST Server                                     |
|      |                                           |
|  Auth + Validation                               |
|      |                                           |
|  Bounded ClientCommand Queue                     |
|      |                                           |
|  Client Thread Executor                          |
|      |                                           |
|  AlertManager -------- OverlayManager            |
|      |                  |                        |
|      |                  +--> ImageElement        |
|      |                  +--> VideoElement        |
|      |                  +--> Debug/Text optional |
|      |                                           |
|      +----------------------> AudioElement        |
|                                                  |
|  AssetCache / Downloader                         |
|                                                  |
|  MediaBackend                                    |
|      +--> NativeImageBackend                     |
|      +--> MinecraftAudioBackend                  |
|      +--> VideoBackend adapter                   |
|           +--> WaterMedia adapter (optional)     |
|           +--> FFmpeg/JavaCPP adapter (future)   |
+--------------------------------------------------+
```

## Module/package proposal

```text
<base-package>/
  StreamOverlayMod.java
  StreamOverlayClient.java

  api/
    RestServer.java
    Router.java
    AuthFilter.java
    JsonCodec.java
    ApiError.java
    dto/

  command/
    ClientCommand.java
    ClientCommandQueue.java
    PlayAlertCommand.java
    CancelAlertCommand.java

  alert/
    AlertManager.java
    AlertInstance.java
    AlertTemplate.java
    AlertTemplateRepository.java
    AlertState.java

  overlay/
    OverlayManager.java
    OverlayElement.java
    OverlayLayout.java
    Anchor.java
    ImageElement.java
    VideoElement.java

  audio/
    AudioElement.java
    AudioHandle.java

  media/
    MediaBackend.java
    MediaSource.java
    BackendCapabilities.java
    image/
    video/
    watermedia/
    ffmpeg/

  render/
    HudOverlayRenderer.java
    OverlayRenderContext.java
    TextureHandle.java

  cache/
    AssetCache.java
    CacheIndex.java
    RemoteAssetDownloader.java

  config/
    ModConfig.java
    ConfigManager.java
    ConfigScreen.java

  security/
    UrlPolicy.java
    RequestLimits.java
    TokenManager.java

  diagnostics/
    MetricsSnapshot.java
```

## Dependency rule

Dependencies point inward:

```text
Fabric/Minecraft adapters ----\
REST adapter -------------------> application/domain interfaces
WaterMedia adapter ------------/
```

The domain/application layer must not import WATERMeDIA-specific classes.

## Overlay model

An `AlertInstance` owns zero or more visual elements and zero or more audio elements.

```text
AlertInstance
  id/eventId
  templateId
  startTime
  duration/termination policy
  state
  elements[]
```

Each visual element contains:

```text
id
media source or texture handle
layout
opacity
zIndex
visibility
lifecycle
```

## Lifecycle

Use an explicit state machine. Example:

```text
NEW
 -> LOADING
 -> READY
 -> PLAYING
 -> FINISHED
 -> DISPOSED
```

Failure path:

```text
NEW/LOADING/READY/PLAYING
 -> FAILED
 -> DISPOSED
```

Cancellation path:

```text
any non-terminal state
 -> CANCELLED
 -> DISPOSED
```

`close()`/dispose operations must be idempotent.

## Queue semantics

Use two separate concepts:

1. **client command queue**: small commands crossing from HTTP/background threads to Minecraft client ownership;
2. **alert playback queue**: product-level policy controlling whether alerts overlap, serialize, replace one another, or drop when overloaded.

Do not conflate them.

## Shutdown order

Recommended shutdown:

1. stop accepting REST requests;
2. reject new downloads/media creation;
3. cancel pending alerts;
4. dispose active overlay/audio handles;
5. stop background executors;
6. close multimedia backend;
7. flush/close cache metadata.
