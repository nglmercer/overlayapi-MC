package dev.streamoverlay.media;

/**
 * The seam between the application and whatever actually decodes media.
 *
 * <p>Nothing above this interface may reference a concrete backend's types. That is what makes
 * the multimedia library replaceable — which matters here for licensing reasons as much as
 * technical ones (see {@code TECH_STACK.md}).
 */
public interface MediaBackend extends AutoCloseable {

    BackendCapabilities capabilities();

    /** Decodes and uploads a still image. Called off the render thread where the backend allows. */
    ImageHandle loadImage(MediaSource source, ImageLoadOptions options) throws MediaException;

    /** Creates a video handle. The clip is not playing until {@link VideoHandle#play()}. */
    VideoHandle createVideo(MediaSource source, VideoOptions options) throws MediaException;

    /** Creates a sound handle. Not playing until {@link AudioHandle#play()}. */
    AudioHandle createAudio(MediaSource source, AudioOptions options) throws MediaException;

    @Override
    void close();
}
