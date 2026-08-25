package dev.streamoverlay.command;

import dev.streamoverlay.overlay.OverlayElement;

/** Client-thread adapter for constructing a diagnostic image element. */
@FunctionalInterface
public interface DebugImageFactory {
    OverlayElement create() throws Exception;
}
