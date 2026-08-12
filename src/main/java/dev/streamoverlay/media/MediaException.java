package dev.streamoverlay.media;

/** A media load or playback failure that has already been converted into a safe message. */
public class MediaException extends Exception {
    public MediaException(String message) {
        super(message);
    }

    public MediaException(String message, Throwable cause) {
        super(message, cause);
    }
}
