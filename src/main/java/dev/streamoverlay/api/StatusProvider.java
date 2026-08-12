package dev.streamoverlay.api;

/**
 * Read-only facts for {@code GET /v1/status}.
 *
 * <p>Everything here must be safe to expose: no filesystem paths, no token, no host names.
 */
public interface StatusProvider {
    String backendName();

    boolean backendReady();

    int imageCacheEntries();

    int commandQueueDepth();
}
