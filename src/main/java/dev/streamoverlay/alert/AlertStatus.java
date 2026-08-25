package dev.streamoverlay.alert;

import java.time.Instant;

/**
 * A thread-safe snapshot of one alert.
 *
 * <p>The live {@link AlertInstance} is client-thread-only, so HTTP requests read these immutable
 * copies instead, published through the registry in {@link AlertManager}.
 */
public record AlertStatus(String alertId, String eventId, AlertState state, Instant startedAt,
                          String error) {

    /** Source-compatible constructor for callers that do not have a failure reason. */
    public AlertStatus(String alertId, String eventId, AlertState state, Instant startedAt) {
        this(alertId, eventId, state, startedAt, null);
    }

    static AlertStatus of(AlertInstance instance) {
        return new AlertStatus(instance.alertId(), instance.eventId(), instance.state(),
                instance.startedAt(), instance.failureReason());
    }
}
