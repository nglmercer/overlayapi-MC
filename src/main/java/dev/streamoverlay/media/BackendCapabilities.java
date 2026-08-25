package dev.streamoverlay.media;

/**
 * What a {@link MediaBackend} can actually do.
 *
 * <p>Callers must branch on these instead of assuming a capability, because the active backend is
 * chosen at runtime and a fallback backend may support strictly less than the primary one.
 */
public record BackendCapabilities(
        String name,
        boolean supportsVideo,
        boolean supportsVideoAudio,
        boolean supportsAlphaVideo,
        boolean supportsAnimatedImages,
        int maxConcurrentVideos
) {
    public static BackendCapabilities imagesAndSoundOnly(String name) {
        return new BackendCapabilities(name, false, false, false, false, 0);
    }

    public static BackendCapabilities imagesAndSoundWithAnimatedImages(String name) {
        return new BackendCapabilities(name, false, false, false, true, 0);
    }
}
