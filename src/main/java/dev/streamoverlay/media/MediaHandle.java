package dev.streamoverlay.media;

/**
 * Base type for anything a backend hands out that owns native or GPU memory.
 *
 * <p>{@link #close()} must be idempotent: the alert lifecycle disposes handles on the success
 * path, the failure path and at shutdown, and those can overlap.
 */
public interface MediaHandle extends AutoCloseable {
    String id();

    @Override
    void close();
}
