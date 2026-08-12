package dev.streamoverlay.render;

import dev.streamoverlay.media.ImageHandle;
import dev.streamoverlay.overlay.ScreenRect;

/**
 * The only drawing surface overlay elements are given.
 *
 * <p>It exposes exactly the operations the product needs, in GUI-scaled coordinates. Elements
 * therefore contain no Minecraft or graphics-API references at all, which keeps them unit
 * testable and keeps the OpenGL/Vulkan question confined to the single implementing adapter.
 */
public interface OverlayRenderContext {

    int guiWidth();

    int guiHeight();

    /** Fills a rectangle with a packed ARGB colour. */
    void fill(ScreenRect rect, int argb);

    /**
     * Draws an image stretched to the rectangle.
     *
     * @param opacity 0..1, multiplied into the texture's own alpha
     */
    void drawImage(ImageHandle image, ScreenRect rect, float opacity);
}
