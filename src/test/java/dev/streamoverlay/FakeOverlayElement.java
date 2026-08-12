package dev.streamoverlay;

import dev.streamoverlay.overlay.AbstractOverlayElement;
import dev.streamoverlay.overlay.OverlayState;
import dev.streamoverlay.render.OverlayRenderContext;

/** A test element that records how often it was drawn and whether it was disposed. */
final class FakeOverlayElement extends AbstractOverlayElement {
    int renderCount;
    int closeCount;
    private final boolean failOnLoad;

    FakeOverlayElement(String id, int zIndex) {
        this(id, zIndex, false);
    }

    FakeOverlayElement(String id, int zIndex, boolean failOnLoad) {
        super(id, zIndex, 1.0f);
        this.failOnLoad = failOnLoad;
    }

    @Override
    public void tick(long nowNanos) {
        if (state() == OverlayState.NEW) {
            transition(OverlayState.LOADING);
            if (failOnLoad) {
                transition(OverlayState.FAILED);
                return;
            }
            transition(OverlayState.READY);
            transition(OverlayState.PLAYING);
        }
    }

    @Override
    public void render(OverlayRenderContext context) {
        renderCount++;
    }

    @Override
    protected void onClose() {
        closeCount++;
    }
}
