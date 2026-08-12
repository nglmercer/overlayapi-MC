package dev.streamoverlay.api;

/** Carries an {@link ApiError} out of a handler to the single place that writes responses. */
public class ApiException extends Exception {
    private final transient ApiError error;

    public ApiException(ApiError error) {
        super(error.message());
        this.error = error;
    }

    public ApiError error() {
        return error;
    }
}
