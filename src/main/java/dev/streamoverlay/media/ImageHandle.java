package dev.streamoverlay.media;

/** A decoded image that has been uploaded to the GPU and can be drawn. */
public interface ImageHandle extends MediaHandle {
    int width();

    int height();

    /** False once {@link #close()} has run; the renderer skips handles that are gone. */
    boolean isValid();
}
