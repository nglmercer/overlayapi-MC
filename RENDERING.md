# Rendering and Layout

## Minecraft 26.2 rendering constraint

Minecraft 26.2 can use an optional Vulkan backend. Fabric's current rendering documentation states that raw OpenGL use is unsupported for 26.2 and that mods should use Minecraft's Blaze3D abstraction.

Therefore the renderer must be backend-conscious.

## HUD rendering

Render stream overlays as HUD/client GUI layers, not world entities.

The exact Fabric/Minecraft hook name must be taken from current 26.2 APIs. Do not reuse old API names from memory if they changed.

## Layout model

Use anchors plus offsets rather than only absolute coordinates.

```java
public enum Anchor {
    TOP_LEFT,
    TOP_CENTER,
    TOP_RIGHT,
    CENTER_LEFT,
    CENTER,
    CENTER_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_CENTER,
    BOTTOM_RIGHT
}
```

Suggested layout record:

```java
public record OverlayLayout(
    Anchor anchor,
    double x,
    double y,
    double width,
    double height,
    SizeMode sizeMode
) {}
```

Support at least:

- pixel-sized overlays in GUI coordinates;
- percentage-of-screen sizing where useful.

## Coordinate policy

Define clearly whether dimensions use:

- raw framebuffer pixels;
- Minecraft GUI-scaled coordinates;
- normalized screen coordinates.

For user-facing layout, prefer GUI-scaled coordinates and anchors. Convert in one centralized layout service.

Do not duplicate coordinate math across element classes.

## Z-order

Sort visible visual elements by a stable ordering:

```text
zIndex ascending + creation sequence as stable tie-breaker
```

Document whether higher values appear above lower values and test it.

## Opacity/blending

- opacity range: `0.0` to `1.0`;
- avoid global render-state leakage;
- explicitly handle alpha semantics of video textures;
- restore/contain render state through Minecraft-supported abstractions.

## Texture lifecycle

Texture ownership must be explicit.

Each handle needs:

```text
created
registered/available
used for frames
released/unregistered
```

Never rely on finalizers/GC for GPU/native cleanup.

## Render-thread budget

The render path should mostly:

- read immutable/synchronized overlay snapshots;
- update time-dependent transforms;
- bind/use already prepared texture handles through supported APIs;
- issue a small number of draw calls.

Do not:

- download files;
- parse JSON;
- decode full images;
- wait for video decode;
- perform disk cache eviction synchronously.

## Backend tests

At minimum test:

- OpenGL backend;
- Vulkan backend where the runtime supports it;
- GUI scale changes;
- resize/fullscreen transitions;
- world enter/leave;
- resource reload;
- alt-tab/minimize behavior where relevant.
