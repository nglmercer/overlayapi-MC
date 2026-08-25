package dev.streamoverlay.alert;

import dev.streamoverlay.StreamOverlay;
import dev.streamoverlay.overlay.OverlayElement;
import dev.streamoverlay.overlay.OverlayState;

import java.time.Instant;
import java.util.List;

/**
 * One running alert and the elements it owns.
 *
 * <p>Owned exclusively by the client thread once started. The alert ends when its duration
 * expires or when every element has reached a terminal state, whichever happens first — a clip
 * that finishes early should not hold the screen, and a stuck decoder must not hold it forever.
 * An alert whose every child failed is reported as {@link AlertState#FAILED}; a partially degraded
 * alert can still finish normally and carries the child error in its status snapshot.
 */
public final class AlertInstance {
    private final String alertId;
    private final String eventId;
    private final String templateId;
    private final long durationMs;
    private final List<OverlayElement> elements;

    private AlertState state = AlertState.QUEUED;
    private Instant startedAt;
    private long startNanos;

    public AlertInstance(String alertId, String eventId, String templateId, long durationMs,
                         List<OverlayElement> elements) {
        this.alertId = alertId;
        this.eventId = eventId;
        this.templateId = templateId;
        this.durationMs = durationMs;
        this.elements = List.copyOf(elements);
    }

    public String alertId() {
        return alertId;
    }

    public String eventId() {
        return eventId;
    }

    public String templateId() {
        return templateId;
    }

    public AlertState state() {
        return state;
    }

    public Instant startedAt() {
        return startedAt;
    }

    public List<OverlayElement> elements() {
        return elements;
    }

    /** Returns the first child failure, if any, for status diagnostics. */
    public String failureReason() {
        for (OverlayElement element : elements) {
            if (element.failureReason() != null) {
                return element.failureReason();
            }
        }
        return null;
    }

    public void start(long nowNanos) {
        if (state != AlertState.QUEUED) {
            return;
        }
        state = AlertState.PLAYING;
        startedAt = Instant.now();
        startNanos = nowNanos;
    }

    /** Advances every child element and recomputes the alert's own state. */
    public void tick(long nowNanos) {
        if (state != AlertState.PLAYING) {
            return;
        }
        for (OverlayElement element : elements) {
            try {
                element.tick(nowNanos);
            } catch (RuntimeException e) {
                StreamOverlay.LOGGER.warn("Element {} of alert {} threw while ticking",
                        element.id(), alertId, e);
                element.cancel();
            }
        }

        boolean expired = nowNanos - startNanos >= durationMs * 1_000_000L;
        if (expired || allElementsTerminal()) {
            state = allElementsFailed() ? AlertState.FAILED : AlertState.FINISHED;
        }
    }

    private boolean allElementsTerminal() {
        for (OverlayElement element : elements) {
            if (!element.state().isTerminal()) {
                return false;
            }
        }
        return true;
    }

    /** True when every element failed, which is worth reporting separately from a normal end. */
    public boolean allElementsFailed() {
        if (elements.isEmpty()) {
            return false;
        }
        for (OverlayElement element : elements) {
            if (element.state() != OverlayState.FAILED) {
                return false;
            }
        }
        return true;
    }

    public void cancel() {
        if (state.isTerminal()) {
            return;
        }
        state = AlertState.CANCELLED;
        for (OverlayElement element : elements) {
            element.cancel();
        }
    }

    /** Disposes every element. Idempotent, and safe to call after a failure. */
    public void dispose() {
        for (OverlayElement element : elements) {
            try {
                element.close();
            } catch (RuntimeException e) {
                StreamOverlay.LOGGER.warn("Element {} of alert {} threw while closing",
                        element.id(), alertId, e);
            }
        }
        if (!state.isTerminal()) {
            state = AlertState.FINISHED;
        }
    }
}
