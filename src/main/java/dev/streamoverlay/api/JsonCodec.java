package dev.streamoverlay.api;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Reads bounded JSON request bodies and writes responses.
 *
 * <p>The body is read through a hard byte limit rather than trusting {@code Content-Length}, so a
 * caller cannot stream an unbounded body into memory by lying in the header or omitting it.
 */
public final class JsonCodec {
    private static final Gson GSON = new Gson();

    private JsonCodec() {
    }

    /**
     * @param maxBytes the configured request-body limit
     * @return the parsed body as an object
     * @throws ApiException if the body is too large, not JSON, or not a JSON object
     */
    public static JsonObject readObject(HttpExchange exchange, int maxBytes) throws ApiException {
        byte[] raw;
        try (InputStream stream = exchange.getRequestBody()) {
            raw = stream.readNBytes(maxBytes + 1);
        } catch (IOException e) {
            throw new ApiException(ApiError.badRequest("Request body could not be read"));
        }
        if (raw.length > maxBytes) {
            throw new ApiException(ApiError.payloadTooLarge(maxBytes));
        }
        if (raw.length == 0) {
            throw new ApiException(ApiError.badRequest("Request body is empty"));
        }
        try {
            JsonElement parsed = JsonParser.parseString(new String(raw, StandardCharsets.UTF_8));
            if (!parsed.isJsonObject()) {
                throw new ApiException(ApiError.badRequest("Request body must be a JSON object"));
            }
            return parsed.getAsJsonObject();
        } catch (JsonSyntaxException e) {
            throw new ApiException(ApiError.badRequest("Request body is not valid JSON"));
        }
    }

    public static void writeJson(HttpExchange exchange, int status, JsonObject body) throws IOException {
        byte[] encoded = GSON.toJson(body).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        // No CORS headers at all: a browser page must not be able to drive the overlay.
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, encoded.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(encoded);
        }
    }

    public static void writeError(HttpExchange exchange, ApiError error, String requestId)
            throws IOException {
        JsonObject envelope = new JsonObject();
        JsonObject detail = new JsonObject();
        detail.addProperty("code", error.code());
        detail.addProperty("message", error.message());
        detail.addProperty("requestId", requestId);
        envelope.add("error", detail);
        writeJson(exchange, error.status(), envelope);
    }
}
