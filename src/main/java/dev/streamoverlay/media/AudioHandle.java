package dev.streamoverlay.media;

/** A playable sound. Volume is the per-element value; the backend applies the master volume. */
public interface AudioHandle extends MediaHandle {
    void play();

    void stop();

    void setVolume(float volume);

    /** True once playback has run to completion or been stopped. */
    boolean isFinished();
}
