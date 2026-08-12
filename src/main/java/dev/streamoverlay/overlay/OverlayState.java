package dev.streamoverlay.overlay;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * The lifecycle every overlay element and audio element moves through.
 *
 * <p>Transitions are enumerated rather than implied so that a backend which reports states out of
 * order cannot leave an element in a shape the renderer or the disposer does not expect.
 */
public enum OverlayState {
    NEW,
    LOADING,
    READY,
    PLAYING,
    FINISHED,
    FAILED,
    CANCELLED,
    DISPOSED;

    private static final Map<OverlayState, Set<OverlayState>> ALLOWED = Map.of(
            NEW, EnumSet.of(LOADING, CANCELLED, FAILED, DISPOSED),
            LOADING, EnumSet.of(READY, FAILED, CANCELLED, DISPOSED),
            READY, EnumSet.of(PLAYING, CANCELLED, FAILED, DISPOSED),
            PLAYING, EnumSet.of(FINISHED, FAILED, CANCELLED, DISPOSED),
            FINISHED, EnumSet.of(DISPOSED),
            FAILED, EnumSet.of(DISPOSED),
            CANCELLED, EnumSet.of(DISPOSED),
            DISPOSED, EnumSet.noneOf(OverlayState.class)
    );

    public boolean canTransitionTo(OverlayState next) {
        return ALLOWED.get(this).contains(next);
    }

    /** True once no further work will happen and the element can be disposed. */
    public boolean isTerminal() {
        return this == FINISHED || this == FAILED || this == CANCELLED || this == DISPOSED;
    }

    /** True when the element should be drawn. */
    public boolean isVisible() {
        return this == READY || this == PLAYING;
    }
}
