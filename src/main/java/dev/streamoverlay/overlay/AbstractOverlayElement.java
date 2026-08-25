package dev.streamoverlay.overlay;

import dev.streamoverlay.StreamOverlay;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Shared state-machine and identity handling for overlay elements.
 *
 * <p>Subclasses call {@link #transition(OverlayState)} rather than assigning the field, so an
 * illegal transition is logged and ignored instead of silently corrupting the lifecycle.
 */
public abstract class AbstractOverlayElement implements OverlayElement {
    private static final AtomicLong SEQUENCE = new AtomicLong();

    private final String id;
    private final int zIndex;
    private final long sequence;
    private final float opacity;

    private OverlayState state = OverlayState.NEW;
    private boolean closed;
    private String failureReason;

    protected AbstractOverlayElement(String id, int zIndex, float opacity) {
        this.id = id;
        this.zIndex = zIndex;
        this.opacity = Math.clamp(opacity, 0.0f, 1.0f);
        this.sequence = SEQUENCE.incrementAndGet();
    }

    @Override
    public final String id() {
        return id;
    }

    @Override
    public final int zIndex() {
        return zIndex;
    }

    @Override
    public final long sequence() {
        return sequence;
    }

    @Override
    public final OverlayState state() {
        return state;
    }

    @Override
    public final String failureReason() {
        return failureReason;
    }

    public final float opacity() {
        return opacity;
    }

    /**
     * @return true if the transition was legal and applied
     */
    protected final boolean transition(OverlayState next) {
        if (state == next) {
            return true;
        }
        if (!state.canTransitionTo(next)) {
            StreamOverlay.LOGGER.warn("Element {} rejected illegal transition {} -> {}", id, state, next);
            return false;
        }
        state = next;
        return true;
    }

    /** Moves this element to FAILED and retains a safe diagnostic for the alert status endpoint. */
    protected final boolean fail(String reason) {
        failureReason = safeReason(reason);
        return transition(OverlayState.FAILED);
    }

    @Override
    public void cancel() {
        if (!state.isTerminal()) {
            transition(OverlayState.CANCELLED);
        }
    }

    /** Subclasses release their handles here; this runs at most once. */
    protected abstract void onClose();

    @Override
    public final void close() {
        if (closed) {
            return;
        }
        closed = true;
        try {
            onClose();
        } catch (RuntimeException e) {
            StreamOverlay.LOGGER.warn("Element {} threw while disposing", id, e);
        } finally {
            state = OverlayState.DISPOSED;
        }
    }

    private static String safeReason(String reason) {
        if (reason == null || reason.isBlank()) {
            return "media element failed";
        }
        String singleLine = reason.replaceAll("[\\r\\n\\t]+", " ").trim();
        return singleLine.length() <= 512 ? singleLine : singleLine.substring(0, 512);
    }
}
