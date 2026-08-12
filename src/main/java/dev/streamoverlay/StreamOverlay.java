package dev.streamoverlay;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Mod-wide constants and the shared logger.
 *
 * <p>This class must stay free of Minecraft imports so it can be referenced from the pure-Java
 * core (REST, alerts, media policy) that is unit tested without a Minecraft runtime.
 */
public final class StreamOverlay {
    public static final String MOD_ID = "streamoverlay";
    public static final String MOD_VERSION = "0.1.0";
    public static final String API_VERSION = "v1";

    public static final Logger LOGGER = LoggerFactory.getLogger("StreamOverlay");

    private StreamOverlay() {
    }
}
