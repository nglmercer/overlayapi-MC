package dev.streamoverlay.overlay;

import dev.streamoverlay.render.OverlayRenderContext;

/**
 * One drawable thing on screen.
 *
 * <p>Implementations are owned by the client thread. {@link #tick(long)} may start work, but must
 * never block on network or decode futures — that is what would stutter the game.
 */
public interface OverlayElement extends AutoCloseable {

    String id();

    OverlayState state();

    /**
     * A bounded, human-readable reason when this element entered {@link OverlayState#FAILED}.
     *
     * <p>Elements which do not expose a more specific reason return {@code null}. This is a
     * diagnostic field only; callers must continue to use {@link #state()} for control flow.
     */
    default String failureReason() {
        return null;
    }

    int zIndex();

    /** Monotonic creation order, used as the stable tie-breaker for equal z-indices. */
    long sequence();

    /** Advances time-dependent state. Called once per client frame. */
    void tick(long nowNanos);

    /** Draws into the current HUD frame. Called only when {@link #state()} is visible. */
    void render(OverlayRenderContext context);

    /** Moves to CANCELLED if the element has not already reached a terminal state. */
    void cancel();

    @Override
    void close();
}
