# Testing Strategy

## Test layers

Use a combination of:

- pure JUnit tests for domain logic;
- Fabric Loader JUnit where integration with loader classes is needed;
- Minecraft GameTest only when appropriate for game integration;
- manual visual/media tests for rendering/audio/native backend behavior.

Fabric documents automated testing for 26.2 using Fabric Loader JUnit and Minecraft GameTest.

## Unit-test targets

High priority:

- `Anchor` coordinate transforms;
- percentage/pixel size conversion;
- config validation;
- URL allow/deny policy;
- asset path traversal protection;
- bearer header parsing;
- request DTO validation;
- duplicate event ID retention;
- alert lifecycle state machine;
- queue overflow policy;
- LRU/cache eviction logic;
- media size/dimension limit calculations;
- cleanup idempotency.

## HTTP tests

Test the REST server outside Minecraft where possible:

- valid authentication;
- missing/invalid token;
- invalid JSON;
- oversized body;
- unsupported content type;
- duplicate event ID;
- queue full;
- endpoint not found;
- cancellation;
- deterministic error envelope.

## Concurrency tests

Test:

- many HTTP requests enqueueing concurrently;
- shutdown while requests are in flight;
- cancellation during image download;
- cancellation during video startup;
- decoder completion racing with cancellation;
- resource reload while overlays exist;
- queue saturation.

Use deterministic synchronization in tests when possible rather than sleeps.

## Visual test assets

Keep small test assets in development resources:

- opaque PNG;
- transparent PNG with edge alpha;
- small WebP if decoder supports it;
- short video without alpha;
- short alpha video if supported;
- clip with audio;
- silent clip;
- malformed/unsupported media fixture.

## Visual acceptance checks

- anchor corners line up correctly;
- GUI scale changes preserve intended placement;
- opacity is correct;
- alpha edges do not show halos;
- video frame aspect ratio is correct;
- z-order is stable;
- no texture persists after disposal;
- cancellation removes visual and audio promptly.

## Backend matrix

Test the supported OS/architecture matrix of the chosen multimedia backend. For Minecraft 26.2, explicitly test rendering with:

- OpenGL backend;
- Vulkan backend when available.

Do not claim backend support solely because the library exposes an API for it; run an integration test.

## Failure-injection tests

Simulate:

- timeout;
- DNS failure;
- HTTP 404/500;
- truncated image;
- huge dimensions in image metadata;
- invalid codec;
- native backend initialization failure;
- GPU allocation failure where mockable;
- disk cache permission failure.
