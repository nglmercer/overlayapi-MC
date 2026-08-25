package dev.streamoverlay.render;

import dev.streamoverlay.StreamOverlay;
import dev.streamoverlay.media.ImageHandle;
import dev.streamoverlay.overlay.OverlayManager;
import dev.streamoverlay.overlay.ScreenRect;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/**
 * Draws the overlay as the last HUD element, on top of the vanilla HUD.
 *
 * <p>Minecraft 26.2 can run on either the OpenGL or the Vulkan backend, so every draw goes through
 * {@link GuiGraphicsExtractor} and a stock {@link RenderPipelines} pipeline. There is no raw GL
 * anywhere in the mod — this class is the only place that touches the rendering API at all.
 */
public final class HudOverlayRenderer implements HudElement, dev.streamoverlay.render.OverlayRenderContext {
    private static final Identifier LAYER_ID =
            Identifier.fromNamespaceAndPath(StreamOverlay.MOD_ID, "overlay");

    private final OverlayManager overlays;

    /** Valid only for the duration of one extractRenderState call. */
    private GuiGraphicsExtractor graphics;

    public HudOverlayRenderer(OverlayManager overlays) {
        this.overlays = overlays;
    }

    public void register() {
        HudElementRegistry.addLast(LAYER_ID, this);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
        this.graphics = graphics;
        try {
            overlays.render(this);
        } finally {
            // Never keep the extractor past the frame it belongs to.
            this.graphics = null;
        }
    }

    // --- OverlayRenderContext ---------------------------------------------------------------

    @Override
    public int guiWidth() {
        return graphics.guiWidth();
    }

    @Override
    public int guiHeight() {
        return graphics.guiHeight();
    }

    @Override
    public void fill(ScreenRect rect, int argb) {
        graphics.fill(rect.x(), rect.y(), rect.right(), rect.bottom(), argb);
    }

    @Override
    public void drawImage(ImageHandle image, ScreenRect rect, float opacity) {
        MinecraftImageHandle handle = switch (image) {
            case MinecraftImageHandle staticImage -> staticImage;
            case AnimatedMinecraftImageHandle animated -> animated.currentFrame();
            default -> null;
        };
        if (handle == null || !handle.isValid()) {
            return;
        }
        int tint = tintFor(opacity);
        // Sampling the full texture into the destination rectangle scales rather than crops.
        graphics.blit(
                RenderPipelines.GUI_TEXTURED,
                handle.identifier(),
                rect.x(), rect.y(),
                0.0F, 0.0F,
                rect.width(), rect.height(),
                handle.width(), handle.height(),
                handle.width(), handle.height(),
                tint);
    }

    /** White with the element opacity in the alpha channel; the shader multiplies it in. */
    static int tintFor(float opacity) {
        int alpha = Math.clamp(Math.round(opacity * 255.0f), 0, 255);
        return (alpha << 24) | 0x00FFFFFF;
    }
}
