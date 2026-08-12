package dev.streamoverlay.overlay;

import dev.streamoverlay.render.OverlayRenderContext;

/**
 * A flat coloured rectangle.
 *
 * <p>Exists for the debug endpoint and for verifying layout/anchor/z-order behaviour without
 * involving any media decoding at all.
 */
public final class SolidColorElement extends AbstractOverlayElement {
    private final OverlayLayout layout;
    private final int argb;

    public SolidColorElement(String id, int zIndex, float opacity, OverlayLayout layout, int argb) {
        super(id, zIndex, opacity);
        this.layout = layout;
        this.argb = argb;
    }

    @Override
    public void tick(long nowNanos) {
        // Nothing to load, so it becomes visible on the first tick it is given.
        if (state() == OverlayState.NEW) {
            transition(OverlayState.LOADING);
            transition(OverlayState.READY);
            transition(OverlayState.PLAYING);
        }
    }

    @Override
    public void render(OverlayRenderContext context) {
        ScreenRect rect = LayoutSolver.solve(layout, context.guiWidth(), context.guiHeight());
        context.fill(rect, applyOpacity(argb, opacity()));
    }

    /** Scales the colour's alpha channel by the element opacity. */
    public static int applyOpacity(int argb, float opacity) {
        int alpha = (argb >>> 24) & 0xFF;
        int scaled = Math.clamp(Math.round(alpha * opacity), 0, 255);
        return (scaled << 24) | (argb & 0x00FFFFFF);
    }

    @Override
    protected void onClose() {
        // No native resources.
    }
}
