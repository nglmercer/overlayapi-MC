package dev.streamoverlay.command;

import dev.streamoverlay.StreamOverlay;

/** Cancels a queued or playing alert and releases its resources. */
public record CancelAlertCommand(String alertId) implements ClientCommand {

    @Override
    public void execute(ClientCommandContext context) {
        if (!context.alerts().cancel(alertId)) {
            StreamOverlay.LOGGER.debug("Cancel requested for unknown alert {}", alertId);
        }
    }
}
