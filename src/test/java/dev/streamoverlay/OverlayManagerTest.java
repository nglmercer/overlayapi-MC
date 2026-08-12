package dev.streamoverlay;

import dev.streamoverlay.alert.AlertInstance;
import dev.streamoverlay.overlay.OverlayManager;
import dev.streamoverlay.overlay.SolidColorElement;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OverlayManagerTest {

    @Test
    void higherZIndexIsDrawnLastSoItAppearsOnTop() {
        OverlayManager overlays = new OverlayManager();
        OrderRecordingElement top = new OrderRecordingElement("top", 10);
        OrderRecordingElement bottom = new OrderRecordingElement("bottom", 0);

        // Listed in the "wrong" order on purpose: z-index must win, not insertion order.
        AlertInstance alert = new AlertInstance("alert_1", null, null, 60_000, List.of(top, bottom));
        alert.start(0);
        alert.tick(1);
        overlays.attach(alert);

        OrderRecordingElement.drawn.clear();
        overlays.render(new RecordingRenderContext());

        assertEquals(List.of("bottom", "top"), OrderRecordingElement.drawn);
    }

    @Test
    void equalZIndexKeepsAStableCreationOrder() {
        OverlayManager overlays = new OverlayManager();
        OrderRecordingElement first = new OrderRecordingElement("first", 5);
        OrderRecordingElement second = new OrderRecordingElement("second", 5);

        AlertInstance alert = new AlertInstance("alert_1", null, null, 60_000, List.of(second, first));
        alert.start(0);
        alert.tick(1);
        overlays.attach(alert);

        for (int frame = 0; frame < 3; frame++) {
            OrderRecordingElement.drawn.clear();
            overlays.render(new RecordingRenderContext());
            // Both share z-index 5, so the tie-break is creation order, not list order.
            assertEquals(List.of("first", "second"), OrderRecordingElement.drawn,
                    "draw order must not change between frames");
        }
    }

    @Test
    void onlyVisibleElementsAreDrawn() {
        OverlayManager overlays = new OverlayManager();
        FakeOverlayElement failed = new FakeOverlayElement("failed", 0, true);
        FakeOverlayElement playing = new FakeOverlayElement("playing", 0);

        AlertInstance alert = new AlertInstance("alert_1", null, null, 60_000, List.of(failed, playing));
        alert.start(0);
        alert.tick(1);
        overlays.attach(alert);
        overlays.render(new RecordingRenderContext());

        assertEquals(0, failed.renderCount, "a failed element must not be drawn");
        assertEquals(1, playing.renderCount);
    }

    @Test
    void anElementThatThrowsIsCancelledRatherThanBreakingTheFrame() {
        OverlayManager overlays = new OverlayManager();
        ThrowingElement bad = new ThrowingElement();
        FakeOverlayElement good = new FakeOverlayElement("good", 100);

        AlertInstance alert = new AlertInstance("alert_1", null, null, 60_000, List.of(bad, good));
        alert.start(0);
        alert.tick(1);
        overlays.attach(alert);
        overlays.render(new RecordingRenderContext());

        assertEquals(1, good.renderCount, "the rest of the HUD frame must still be drawn");
        assertTrue(bad.state().isTerminal());
    }

    @Test
    void opacityScalesTheAlphaChannelOnly() {
        assertEquals(0x80FF0000, SolidColorElement.applyOpacity(0xFFFF0000, 0.5019608f));
        assertEquals(0x00FF0000, SolidColorElement.applyOpacity(0xFFFF0000, 0.0f));
        assertEquals(0xFFFF0000, SolidColorElement.applyOpacity(0xFFFF0000, 1.0f));
    }

    private static final class OrderRecordingElement extends dev.streamoverlay.overlay.AbstractOverlayElement {
        static final List<String> drawn = new java.util.ArrayList<>();

        OrderRecordingElement(String id, int zIndex) {
            super(id, zIndex, 1.0f);
        }

        @Override
        public void tick(long nowNanos) {
            transition(dev.streamoverlay.overlay.OverlayState.LOADING);
            transition(dev.streamoverlay.overlay.OverlayState.READY);
            transition(dev.streamoverlay.overlay.OverlayState.PLAYING);
        }

        @Override
        public void render(dev.streamoverlay.render.OverlayRenderContext context) {
            drawn.add(id());
        }

        @Override
        protected void onClose() {
        }
    }

    private static final class ThrowingElement extends dev.streamoverlay.overlay.AbstractOverlayElement {
        ThrowingElement() {
            super("bad", 0, 1.0f);
        }

        @Override
        public void tick(long nowNanos) {
            transition(dev.streamoverlay.overlay.OverlayState.LOADING);
            transition(dev.streamoverlay.overlay.OverlayState.READY);
            transition(dev.streamoverlay.overlay.OverlayState.PLAYING);
        }

        @Override
        public void render(dev.streamoverlay.render.OverlayRenderContext context) {
            throw new IllegalStateException("boom");
        }

        @Override
        protected void onClose() {
        }
    }
}
