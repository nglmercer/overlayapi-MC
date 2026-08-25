package dev.streamoverlay.command;

import dev.streamoverlay.StreamOverlay;
import dev.streamoverlay.alert.AlertInstance;
import dev.streamoverlay.overlay.OverlayElement;

import java.util.List;

/** Creates the in-memory texture diagnostic on the client thread. */
public record DebugImageCommand(String alertId, long durationMs) implements ClientCommand {

    @Override
    public void execute(ClientCommandContext context) {
        DebugImageFactory factory = context.debugImages();
        if (factory == null) {
            context.alerts().fail(alertId, null, "the debug image adapter is unavailable");
            return;
        }
        OverlayElement element = null;
        try {
            element = factory.create();
            if (element == null) {
                throw new IllegalStateException("the debug image adapter returned no element");
            }
            AlertInstance instance = new AlertInstance(alertId, null, "debug-image", durationMs,
                    List.of(element));
            context.alerts().submit(instance, System.currentTimeMillis());
        } catch (Exception e) {
            if (element != null) {
                element.close();
            }
            StreamOverlay.LOGGER.error("Debug image alert {} could not be created", alertId, e);
            context.alerts().fail(alertId, null, "debug image could not be created");
        }
    }
}
