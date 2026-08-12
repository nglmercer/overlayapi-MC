package dev.streamoverlay.command;

/**
 * Marshals work onto the Minecraft client thread.
 *
 * <p>Declared as an interface so the core can hand GPU-touching work to the client without
 * importing Minecraft, and so tests can run the same pipelines inline.
 */
@FunctionalInterface
public interface ClientExecutor {
    void execute(Runnable task);
}
