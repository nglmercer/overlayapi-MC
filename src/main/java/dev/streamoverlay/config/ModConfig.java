package dev.streamoverlay.config;

import java.util.List;

/**
 * Immutable configuration snapshot.
 *
 * <p>Instances are only ever produced through {@link #validated()}, so any object handed to the
 * rest of the mod already has bounds-checked fields. Reloading builds a brand new instance and
 * swaps it atomically; the previous instance stays valid for anything mid-flight.
 */
public record ModConfig(
        Api api,
        Alerts alerts,
        Media media,
        Cache cache,
        Audio audio
) {
    public record Api(
            boolean enabled,
            String bind,
            int port,
            boolean authRequired,
            int maxRequestBytes,
            int backlog
    ) {
        static Api defaults() {
            return new Api(true, "127.0.0.1", 8765, true, 65536, 16);
        }

        public Api validated() {
            String boundAddress = bind == null || bind.isBlank() ? "127.0.0.1" : bind.trim();
            return new Api(
                    enabled,
                    boundAddress,
                    clamp(port, 1, 65535, 8765),
                    // Fail closed: authentication can only be disabled on loopback.
                    authRequired || !isLoopback(boundAddress),
                    clamp(maxRequestBytes, 1024, 4 * 1024 * 1024, 65536),
                    clamp(backlog, 1, 256, 16)
            );
        }

        public boolean isLoopbackOnly() {
            return isLoopback(bind);
        }

        private static boolean isLoopback(String address) {
            return "127.0.0.1".equals(address) || "::1".equals(address) || "localhost".equals(address);
        }
    }

    public record Alerts(
            int maxQueued,
            int maxActive,
            long defaultDurationMs,
            long maxDurationMs,
            long duplicateEventRetentionMs,
            int maxElementsPerAlert,
            int commandQueueCapacity
    ) {
        static Alerts defaults() {
            return new Alerts(32, 3, 5000L, 30000L, 300000L, 16, 256);
        }

        public Alerts validated() {
            long maxDuration = clamp(maxDurationMs, 100L, 600_000L, 30_000L);
            return new Alerts(
                    clamp(maxQueued, 1, 1024, 32),
                    clamp(maxActive, 1, 32, 3),
                    clamp(defaultDurationMs, 100L, maxDuration, Math.min(5000L, maxDuration)),
                    maxDuration,
                    clamp(duplicateEventRetentionMs, 0L, 24L * 60 * 60 * 1000, 300_000L),
                    clamp(maxElementsPerAlert, 1, 64, 16),
                    clamp(commandQueueCapacity, 8, 4096, 256)
            );
        }
    }

    public record Media(
            boolean allowRemoteHttps,
            boolean allowRemoteHttp,
            boolean allowPrivateNetworks,
            List<String> allowedHosts,
            long maxDownloadBytes,
            long maxImagePixels,
            int maxImageWidth,
            int maxImageHeight,
            int maxVideoWidth,
            int maxVideoHeight,
            int maxConcurrentDownloads,
            int maxConcurrentVideos,
            int connectTimeoutMs,
            int readTimeoutMs,
            int maxRedirects
    ) {
        static Media defaults() {
            return new Media(true, false, false, List.of(), 20_971_520L, 16_777_216L,
                    8192, 8192, 1920, 1080, 4, 2, 5000, 15000, 3);
        }

        /**
         * Compatibility constructor for integrations using the pre-image-dimension schema.
         * Images use the native 8192x8192 cap until explicit image dimensions are configured.
         */
        public Media(boolean allowRemoteHttps, boolean allowRemoteHttp, boolean allowPrivateNetworks,
                     List<String> allowedHosts, long maxDownloadBytes, long maxImagePixels,
                     int maxVideoWidth, int maxVideoHeight, int maxConcurrentDownloads,
                     int maxConcurrentVideos, int connectTimeoutMs, int readTimeoutMs,
                     int maxRedirects) {
            this(allowRemoteHttps, allowRemoteHttp, allowPrivateNetworks, allowedHosts,
                    maxDownloadBytes, maxImagePixels, 8192, 8192, maxVideoWidth, maxVideoHeight,
                    maxConcurrentDownloads, maxConcurrentVideos, connectTimeoutMs, readTimeoutMs,
                    maxRedirects);
        }

        public Media validated() {
            return new Media(
                    allowRemoteHttps,
                    allowRemoteHttp,
                    allowPrivateNetworks,
                    allowedHosts == null ? List.of() : List.copyOf(allowedHosts),
                    clamp(maxDownloadBytes, 1024L, 512L * 1024 * 1024, 20_971_520L),
                    clamp(maxImagePixels, 1024L, 268_435_456L, 16_777_216L),
                    clamp(maxImageWidth, 16, 16384, 8192),
                    clamp(maxImageHeight, 16, 16384, 8192),
                    clamp(maxVideoWidth, 16, 7680, 1920),
                    clamp(maxVideoHeight, 16, 4320, 1080),
                    clamp(maxConcurrentDownloads, 1, 32, 4),
                    clamp(maxConcurrentVideos, 1, 8, 2),
                    clamp(connectTimeoutMs, 250, 60_000, 5000),
                    clamp(readTimeoutMs, 250, 300_000, 15_000),
                    clamp(maxRedirects, 0, 10, 3)
            );
        }
    }

    public record Cache(
            boolean enabled,
            long maxDiskBytes,
            int maxEntries,
            int maxAgeDays,
            int maxMemoryTextures
    ) {
        static Cache defaults() {
            return new Cache(true, 268_435_456L, 1000, 30, 64);
        }

        public Cache validated() {
            return new Cache(
                    enabled,
                    clamp(maxDiskBytes, 1024L * 1024, 8L * 1024 * 1024 * 1024, 268_435_456L),
                    clamp(maxEntries, 1, 100_000, 1000),
                    clamp(maxAgeDays, 1, 3650, 30),
                    clamp(maxMemoryTextures, 1, 1024, 64)
            );
        }
    }

    public record Audio(float masterVolume) {
        static Audio defaults() {
            return new Audio(1.0f);
        }

        public Audio validated() {
            float volume = Float.isFinite(masterVolume) ? masterVolume : 1.0f;
            return new Audio(Math.clamp(volume, 0.0f, 1.0f));
        }
    }

    public static ModConfig defaults() {
        return new ModConfig(Api.defaults(), Alerts.defaults(), Media.defaults(),
                Cache.defaults(), Audio.defaults());
    }

    /**
     * Returns a copy with every field coerced into its supported range. Out-of-range values are
     * clamped rather than rejected so a slightly wrong config file never prevents startup.
     */
    public ModConfig validated() {
        return new ModConfig(
                (api == null ? Api.defaults() : api).validated(),
                (alerts == null ? Alerts.defaults() : alerts).validated(),
                (media == null ? Media.defaults() : media).validated(),
                (cache == null ? Cache.defaults() : cache).validated(),
                (audio == null ? Audio.defaults() : audio).validated()
        );
    }

    private static int clamp(int value, int min, int max, int fallback) {
        if (value < min || value > max) {
            return fallback < min || fallback > max ? min : fallback;
        }
        return value;
    }

    private static long clamp(long value, long min, long max, long fallback) {
        if (value < min || value > max) {
            return fallback < min || fallback > max ? min : fallback;
        }
        return value;
    }
}
