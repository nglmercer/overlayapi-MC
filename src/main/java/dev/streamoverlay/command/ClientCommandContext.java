package dev.streamoverlay.command;

import dev.streamoverlay.alert.AlertManager;
import dev.streamoverlay.alert.ElementFactory;
import dev.streamoverlay.config.ModConfig;

/**
 * Everything a command is allowed to touch.
 *
 * <p>Passing this in rather than reaching for global state keeps the set of client-thread-owned
 * objects explicit and makes commands testable without a client.
 */
public record ClientCommandContext(
        AlertManager alerts,
        ElementFactory elements,
        ModConfig config,
        DebugImageFactory debugImages
) {
    /** Keeps non-rendering unit tests and integrations source-compatible. */
    public ClientCommandContext(AlertManager alerts, ElementFactory elements, ModConfig config) {
        this(alerts, elements, config, null);
    }
}
