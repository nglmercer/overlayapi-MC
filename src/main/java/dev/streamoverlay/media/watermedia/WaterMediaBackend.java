package dev.streamoverlay.media.watermedia;

import dev.streamoverlay.media.AudioHandle;
import dev.streamoverlay.media.AudioOptions;
import dev.streamoverlay.media.BackendCapabilities;
import dev.streamoverlay.media.ImageHandle;
import dev.streamoverlay.media.ImageLoadOptions;
import dev.streamoverlay.media.MediaBackend;
import dev.streamoverlay.media.MediaException;
import dev.streamoverlay.media.MediaSource;
import dev.streamoverlay.media.VideoHandle;
import dev.streamoverlay.media.VideoOptions;

/**
 * Placeholder for a WATERMeDIA-backed video implementation.
 *
 * <p>This class exists to hold the seam, not to hide an implementation. It is deliberately not
 * wired up, for two reasons recorded in {@code TECH_STACK.md} and {@code DECISIONS.md}:
 *
 * <ol>
 *   <li><b>Licensing.</b> WATERMeDIA v3 is published under PolyForm Strict, which forbids
 *       commercial use without separate permission. That is a release gate, not a coding detail,
 *       so it must be cleared before the dependency is added to the build.</li>
 *   <li><b>API drift.</b> v3 is evolving. Its MRL/MediaPlayer/graphics-engine surface, its
 *       threading expectations and its texture-handle semantics must be read from the exact
 *       version pinned in the build rather than reproduced from documentation.</li>
 * </ol>
 *
 * <p>When it is implemented, everything WATERMeDIA-specific stays inside this package: the rest
 * of the mod only ever sees {@link MediaBackend} and the handle interfaces. Swapping in a direct
 * FFmpeg/JavaCPP backend later must require no change above this line.
 */
public final class WaterMediaBackend implements MediaBackend {

    /** Reported reason the backend is inactive, surfaced through {@code GET /v1/status}. */
    public static final String UNAVAILABLE_REASON =
            "WATERMeDIA backend is not enabled in this build (license review pending)";

    @Override
    public BackendCapabilities capabilities() {
        return new BackendCapabilities("watermedia-unavailable", false, false, false, false, 0);
    }

    @Override
    public ImageHandle loadImage(MediaSource source, ImageLoadOptions options) throws MediaException {
        throw new MediaException(UNAVAILABLE_REASON);
    }

    @Override
    public VideoHandle createVideo(MediaSource source, VideoOptions options) throws MediaException {
        throw new MediaException(UNAVAILABLE_REASON);
    }

    @Override
    public AudioHandle createAudio(MediaSource source, AudioOptions options) throws MediaException {
        throw new MediaException(UNAVAILABLE_REASON);
    }

    @Override
    public void close() {
    }
}
