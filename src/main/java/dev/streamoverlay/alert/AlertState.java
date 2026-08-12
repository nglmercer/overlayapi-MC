package dev.streamoverlay.alert;

/** Lifecycle of a whole alert, as reported by {@code GET /v1/alerts/{alertId}}. */
public enum AlertState {
    QUEUED,
    PLAYING,
    FINISHED,
    CANCELLED,
    FAILED;

    public boolean isTerminal() {
        return this == FINISHED || this == CANCELLED || this == FAILED;
    }
}
