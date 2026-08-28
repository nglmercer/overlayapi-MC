# Rendering & Layout

How the overlay turns element specs into pixels — without ever calling raw OpenGL.

## Rendering Guarantee

> Minecraft 26.2 ships an optional **Vulkan** backend. Raw GL calls (`GL11.*`, `GlStateManager`) from ordinary mod code would break under Vulkan and are therefore forbidden. All drawing goes through **Minecraft / Blaze3D abstractions** or through a `MediaBackend` adapter whose compatibility is explicitly isolated.

- Images, solids and debug textures use Minecraft's `GuiGraphics` / `RenderSystem` textured blit.
- Audio goes through Minecraft's `SoundManager` (`src/main/java/dev/streamoverlay/audio/MinecraftAudioHandle.java`, `mixin/SoundManagerAccessor.java`).
- Video, when enabled, is behind `MediaBackend` / `WaterMediaBackend` — never leaked into domain layers.

This keeps the mod compatible with both the GL and Vulkan renderers.

## Coordinate System

All layout is in **GUI-scaled coordinates** (`src/main/java/dev/streamoverlay/overlay/OverlayLayout.java:10`). That is the same space Minecraft uses for its own HUD: `0,0` is the top-left of the window after GUI scale, and `width/height` match `Minecraft.getWindow().getGuiScaledWidth/Height()`.

- Resizing the window or changing GUI scale reflows the overlay automatically — anchors are fractions of the current scaled size.
- No element can exceed `MAX_DIMENSION = 8192` in any axis (`OverlayLayout.java:19`).

## Anchors

`src/main/java/dev/streamoverlay/overlay/Anchor.java:10` — nine points. Each carries the fraction of the screen it attaches to:

```
TOP_LEFT (0,0)      TOP_CENTER (0.5,0)      TOP_RIGHT (1,0)
CENTER_LEFT (0,0.5)  CENTER (0.5,0.5)       CENTER_RIGHT (1,0.5)
BOTTOM_LEFT (0,1)   BOTTOM_CENTER (0.5,1)   BOTTOM_RIGHT (1,1)
```

Placement:

```
screenX = anchor.fractionX * guiWidth  + layout.x
screenY = anchor.fractionY * guiHeight + layout.y
```

`x`/`y` are **offsets from the anchor**, in GUI pixels (−8192 … 8192). The element is aligned so the matching point of its own bounding box sits at the anchor. Example: `TOP_RIGHT` with `x = -24` sits 24 px in from the right edge regardless of element width or resolution — the rect's top-right corner is at the offset.

Parsing is case-insensitive (`Anchor.parse():38`); unknown anchors are `400`.

## Layout Object

```json
{
  "anchor": "TOP_CENTER",
  "x": 0,
  "y": 24,
  "width": 420,
  "height": 96,
  "sizeMode": "PIXELS"
}
```

| Field | Default | Constraints | Notes |
|-------|---------|-------------|-------|
| `anchor` | `TOP_LEFT` | one of the nine above | Missing → `TOP_LEFT`. |
| `x`, `y` | `0` | −8192 … 8192, finite | GUI pixel offset from anchor. |
| `width`, `height` | — | required | Interpretation depends on `sizeMode`. |
| `sizeMode` | `PIXELS` | `PIXELS` \| `PERCENT` | `PIXELS`: 1 … 8192. `PERCENT`: 0 … 1.0 as fraction of screen axis (`OverlayLayout.java:38`). |

`width`/`height` are **element size**, not screen size. In `PERCENT` mode an element with `width: 0.5` is half the screen wide, centred according to its anchor + offset.

## Visual Stacking

`OverlayManager` (`src/main/java/dev/streamoverlay/overlay/OverlayManager.java:19`) owns draw order:

- Sorted by `zIndex` ascending — **higher draws later, appears on top**.
- Ties broken by `sequence` (creation order) — stable, no flicker (`OverlayManager.java:22`).
- Only elements whose `OverlayState.isVisible()` (`READY` or `PLAYING`) are drawn (`OverlayManager.java:54`).
- One bad element's exception is caught, logged, and that element is cancelled — it never takes down the whole HUD frame (`OverlayManager.java:65`).

## Element Types & What They Draw

| Type | Visual | Notes |
|------|--------|-------|
| `solid` | Filled rectangle | `color` is ARGB `uint32` (e.g. `4278190335` = `0xFF0000FF` opaque blue). No `source`. Respects `opacity`. |
| `image` | Textured quad | PNG/JPEG/GIF (bounded animated GIF). Backed by `MinecraftImageHandle` / `AnimatedMinecraftImageHandle`. |
| `video` | Textured quad (video frame) | Disabled unless a backend reports `supportsVideo()`. See [Media & Cache](media-and-cache.md). |
| `audio` | *(no visual)* | No `layout`. Played via Minecraft audio. `volume` and `loop` apply here and to `video`. |

`opacity` is 0.0 … 1.0 on every visual type and is applied as the quad's alpha (`ElementSpec.java:40`). `volume` is 0.0 … 1.0 for audible types.

## HUD Integration

`HudOverlayRenderer` is registered as a Fabric HUD callback and delegates to `OverlayManager.render(OverlayRenderContext)` each frame:

- `OverlayRenderContext` is the thin adapter over `GuiGraphics` / `DrawContext` — the only place that touches Blaze3D remains behind this seam, so a renderer change touches one class.
- `drawList` is a reused buffer, not a per-frame stream allocation (`OverlayManager.java:50`).
- `OverlayManager.attach/detach` are called only from the client thread via `AlertManager.promoteQueued` / `retire` (`src/main/java/dev/streamoverlay/alert/AlertManager.java:122`), so `render()` needs no synchronization.

## Threading

```
HTTP thread              Client thread                Render thread
──────────               ─────────────                ─────────────
POST /v1/alerts ──► offer(PlayAlertCommand)
                         drain queue
                         validate + resolve sources
                         create handles
                         attach() ─────────────────► render() per frame
                                                     (reads visible elements)
                         tick() checks FINISHED
                         detach() + dispose()
```

- `RestServer` never touches `OverlayManager` or `OverlayRenderContext`.
- Texture upload for images happens off the render thread where the backend allows; the final `registerTexture` / `upload` is marshalled to the render thread.
- Blocking network and image decode never run on the render thread.

## Examples

Centered banner, 420×96, near the top:

```json
{"anchor":"TOP_CENTER","x":0,"y":24,"width":420,"height":96}
```

Bottom-right avatar, 64×64:

```json
{"anchor":"BOTTOM_RIGHT","x":-16,"y":-16,"width":64,"height":64}
```

Half-width bar at the bottom:

```json
{"anchor":"BOTTOM_CENTER","x":0,"y":-32,"width":0.5,"height":32,"sizeMode":"PERCENT"}
```

Stack two elements — highlight on top of banner — via `zIndex`:

```json
[
  {"id":"banner","type":"solid","color":-16711936,"layout":{"anchor":"TOP_CENTER","x":0,"y":24,"width":420,"height":96},"zIndex":5},
  {"id":"highlight","type":"solid","color":-256,"layout":{"anchor":"TOP_CENTER","x":0,"y":24,"width":10,"height":96},"zIndex":6}
]
```

Exactly the pattern in `examples/templates/donation.json:1`.
