package dev.streamoverlay.command;

import dev.streamoverlay.StreamOverlay;
import dev.streamoverlay.alert.AlertInstance;
import dev.streamoverlay.alert.AlertRequest;
import dev.streamoverlay.alert.ElementFactory;
import dev.streamoverlay.overlay.OverlayElement;

import java.util.List;

/**
 * Builds and submits one alert on the client thread.
 *
 * <p>The alert id is assigned by the HTTP handler before enqueueing so the caller can be given it
 * in the 202 response without waiting for a tick.
 */
public record PlayAlertCommand(String alertId, AlertRequest request) implements ClientCommand {

    @Override
    public void execute(ClientCommandContext context) {
        List<OverlayElement> elements;
        try {
            elements = context.elements().build(request.elements(), request.variables());
        } catch (ElementFactory.BuildException e) {
            StreamOverlay.LOGGER.warn("Alert {} could not be built: {}", alertId, e.getMessage());
            context.alerts().fail(alertId, request.eventId(), e.getMessage());
            return;
        } catch (RuntimeException e) {
            StreamOverlay.LOGGER.error("Alert {} failed while being built", alertId, e);
            context.alerts().fail(alertId, request.eventId(), "alert could not be built");
            return;
        }

        AlertInstance instance = new AlertInstance(alertId, request.eventId(), request.templateId(),
                request.durationMs(), elements);
        context.alerts().submit(instance, System.currentTimeMillis());
    }
}
