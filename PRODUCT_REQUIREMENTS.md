# Product Requirements

## Problem

Streamers need Minecraft itself to display lightweight live alerts without running a full browser inside the game. The external streaming/automation system already knows when an event occurs; Minecraft only needs a small local control API and a media compositor.

## v1 functional requirements

The mod must support:

- local REST control;
- health/status reporting;
- showing/hiding overlays;
- profile pictures from HTTPS URLs;
- local static image assets;
- short video overlays;
- sounds;
- configurable position, anchor, size, opacity, z-order, duration;
- alert templates that combine multiple media elements;
- cache of remote profile pictures;
- cancellation by alert/event ID;
- graceful cleanup on world leave, resource reload, mod shutdown, or client close.

## v1 preferred capabilities

- WebP profile images if the chosen decoder supports them safely;
- transparent video/animated overlay format when backend support is verified;
- per-template defaults;
- queue policy for bursts of events;
- observability counters for active alerts and cache usage.

## Explicit non-goals for v1

Do not implement:

- embedded browser;
- HTML/CSS/JavaScript;
- arbitrary websites;
- Twitch/YouTube/Kick OAuth in the mod;
- chat ingestion in the mod;
- OBS control;
- server-side multiplayer broadcast;
- arbitrary shell commands;
- arbitrary filesystem browsing;
- arbitrary user-supplied shaders;
- a general purpose video editor.

External automation integrations belong outside the Minecraft mod. Examples: Streamer.bot, a Node service, Python, or an OBS companion application can call the REST API.

## User experience

Default behavior should require minimal setup:

1. Install Fabric + Fabric API + the mod and any required multimedia runtime dependency.
2. Launch Minecraft.
3. Mod generates configuration and a local API token.
4. User can test an alert from an in-game configuration screen or a documented `curl` command.
5. External stream automation sends alert events to localhost.

## Reliability requirements

- Invalid external input must not crash the client.
- A failed media element may fail independently when possible; the rest of an alert can continue.
- Repeated profile image URLs should hit cache.
- Duplicate event IDs should be idempotent or explicitly rejected according to endpoint semantics.
- Shutdown must dispose media backends and native resources.

## Security requirements

See `SECURITY.md`. The essential defaults are:

- localhost-only;
- bearer token;
- HTTPS-only for remote media unless explicitly relaxed;
- no arbitrary local file paths from API callers;
- limits on payload size, media download size, decoded dimensions, duration, overlay count, and concurrent downloads.
