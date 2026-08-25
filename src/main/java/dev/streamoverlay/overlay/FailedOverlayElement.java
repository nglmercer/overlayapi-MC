package dev.streamoverlay.overlay;

import dev.streamoverlay.render.OverlayRenderContext;

/**
 * A terminal placeholder for one element that could not be created.
 *
 * <p>It owns no media resource and draws nothing. Keeping it in the alert's element list preserves
 * the alert lifecycle and exposes the failure through status diagnostics without making unrelated
 * solid or image elements disappear.
 */
public final class FailedOverlayElement extends AbstractOverlayElement {
    public FailedOverlayElement(String id, int zIndex, float opacity, String reason) {
        super(id, zIndex, opacity);
        fail(reason);
    }

    @Override
    public void tick(long nowNanos) {
        // The element is already terminal and owns no asynchronous work.
    }

    @Override
    public void render(OverlayRenderContext context) {
        // Failed media is intentionally invisible.
    }

    @Override
    protected void onClose() {
        // No native resources were acquired.
    }
}
