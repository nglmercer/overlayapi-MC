package dev.streamoverlay.media;

/**
 * A short video clip.
 *
 * <p>{@link #tick(long)} is called from the client thread every frame and is where a backend
 * advances presentation time and uploads the next frame. {@link #currentFrame()} returns the
 * image to draw, or {@code null} while the first frame is still being decoded.
 */
public interface VideoHandle extends MediaHandle {
    void play();

    void stop();

    void setVolume(float volume);

    void tick(long nowNanos);

    ImageHandle currentFrame();

    boolean isFinished();

    boolean isFailed();
}
