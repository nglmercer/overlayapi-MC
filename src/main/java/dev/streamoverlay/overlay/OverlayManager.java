package dev.streamoverlay.overlay;

import dev.streamoverlay.StreamOverlay;
import dev.streamoverlay.alert.AlertInstance;
import dev.streamoverlay.render.OverlayRenderContext;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Keeps the draw order for everything currently on screen.
 *
 * <p>Alerts are attached and detached by the alert manager; this class only decides what is drawn
 * and in what order. Sorting is by z-index ascending — higher values draw later and therefore
 * appear on top — with creation sequence as a stable tie-breaker so two elements sharing a
 * z-index never flicker between frames.
 */
public final class OverlayManager {
    private static final Comparator<OverlayElement> DRAW_ORDER =
            Comparator.comparingInt(OverlayElement::zIndex)
                    .thenComparingLong(OverlayElement::sequence);

    private final List<AlertInstance> attached = new ArrayList<>();
    private final List<OverlayElement> drawList = new ArrayList<>();

    public void attach(AlertInstance instance) {
        attached.add(instance);
    }

    public void detach(AlertInstance instance) {
        attached.remove(instance);
    }

    public int activeElementCount() {
        int count = 0;
        for (AlertInstance instance : attached) {
            count += instance.elements().size();
        }
        return count;
    }

    /**
     * Draws every visible element.
     *
     * <p>The draw list is a reused buffer rather than a stream, because this runs on the render
     * thread once per frame and should not allocate per element.
     */
    public void render(OverlayRenderContext context) {
        drawList.clear();
        for (AlertInstance instance : attached) {
            for (OverlayElement element : instance.elements()) {
                if (element.state().isVisible()) {
                    drawList.add(element);
                }
            }
        }
        if (drawList.isEmpty()) {
            return;
        }
        drawList.sort(DRAW_ORDER);
        for (OverlayElement element : drawList) {
            try {
                element.render(context);
            } catch (RuntimeException e) {
                // One bad element must not take down the whole HUD frame.
                StreamOverlay.LOGGER.warn("Element {} threw while rendering", element.id(), e);
                element.cancel();
            }
        }
        drawList.clear();
    }

    public void detachAll() {
        attached.clear();
        drawList.clear();
    }
}
