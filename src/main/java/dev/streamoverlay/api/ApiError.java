package dev.streamoverlay.api;

/**
 * The common error envelope from {@code REST_API.md}.
 *
 * <p>Messages are written for a human integrating against the API and never contain stack traces,
 * filesystem paths or the bearer token.
 */
public record ApiError(int status, String code, String message) {

    public static ApiError badRequest(String message) {
        return new ApiError(400, "INVALID_REQUEST", message);
    }

    public static ApiError unauthorized() {
        return new ApiError(401, "UNAUTHORIZED", "A valid bearer token is required");
    }

    public static ApiError notFound(String message) {
        return new ApiError(404, "NOT_FOUND", message);
    }

    public static ApiError methodNotAllowed() {
        return new ApiError(405, "METHOD_NOT_ALLOWED", "Unsupported method for this endpoint");
    }

    public static ApiError payloadTooLarge(int limit) {
        return new ApiError(413, "PAYLOAD_TOO_LARGE", "Request body exceeds " + limit + " bytes");
    }

    public static ApiError conflict(String message) {
        return new ApiError(409, "CONFLICT", message);
    }

    public static ApiError unavailable(String message) {
        return new ApiError(503, "UNAVAILABLE", message);
    }

    public static ApiError internal() {
        return new ApiError(500, "INTERNAL_ERROR", "The request could not be processed");
    }
}
