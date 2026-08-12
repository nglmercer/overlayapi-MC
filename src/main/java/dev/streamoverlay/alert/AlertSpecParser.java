package dev.streamoverlay.alert;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.streamoverlay.config.ModConfig;
import dev.streamoverlay.overlay.Anchor;
import dev.streamoverlay.overlay.OverlayLayout;
import dev.streamoverlay.overlay.SizeMode;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Turns untrusted JSON into validated alert records.
 *
 * <p>Parsing is explicit rather than reflective so every field has a stated type, range and
 * length. Anything unparseable raises {@link ValidationException}, which the HTTP layer maps to a
 * 400 with the common error envelope.
 */
public final class AlertSpecParser {
    /** Maximum length for caller-supplied identifiers and variable values. */
    public static final int MAX_STRING_LENGTH = 2048;
    private static final int MAX_VARIABLES = 32;

    private final ModConfig.Alerts limits;

    public AlertSpecParser(ModConfig.Alerts limits) {
        this.limits = limits;
    }

    /** Thrown for any malformed or out-of-range input. The message is safe to return to callers. */
    public static class ValidationException extends Exception {
        public ValidationException(String message) {
            super(message);
        }
    }

    /** Parses the body of {@code POST /v1/alerts}. */
    public AlertRequest parseAlertRequest(JsonObject root) throws ValidationException {
        String eventId = optionalString(root, "eventId", null);
        long duration = optionalDuration(root, limits.defaultDurationMs());

        JsonArray elements = requireArray(root, "elements");
        if (elements.isEmpty()) {
            throw new ValidationException("alert must contain at least one element");
        }
        if (elements.size() > limits.maxElementsPerAlert()) {
            throw new ValidationException("alert exceeds the maximum of "
                    + limits.maxElementsPerAlert() + " elements");
        }

        List<ElementSpec> specs = parseElements(elements);
        return new AlertRequest(eventId, null, duration, specs, Map.of());
    }

    /** Parses the body of {@code POST /v1/alerts/play}. */
    public PlayRequest parsePlayRequest(JsonObject root) throws ValidationException {
        String template = requireString(root, "template");
        String eventId = optionalString(root, "eventId", null);

        Map<String, String> variables = new LinkedHashMap<>();
        if (root.has("variables") && !root.get("variables").isJsonNull()) {
            JsonElement raw = root.get("variables");
            if (!raw.isJsonObject()) {
                throw new ValidationException("'variables' must be an object");
            }
            for (Map.Entry<String, JsonElement> entry : raw.getAsJsonObject().entrySet()) {
                if (variables.size() >= MAX_VARIABLES) {
                    throw new ValidationException("too many variables");
                }
                JsonElement value = entry.getValue();
                if (!value.isJsonPrimitive()) {
                    throw new ValidationException("variable '" + entry.getKey() + "' must be a scalar");
                }
                String text = value.getAsString();
                if (text.length() > MAX_STRING_LENGTH) {
                    throw new ValidationException("variable '" + entry.getKey() + "' is too long");
                }
                variables.put(entry.getKey(), text);
            }
        }
        return new PlayRequest(template, eventId, variables);
    }

    /** The parsed form of a template-driven play request. */
    public record PlayRequest(String template, String eventId, Map<String, String> variables) {
    }

    /** Parses a stored template document. */
    public AlertTemplate parseTemplate(String fallbackId, JsonObject root) throws ValidationException {
        String id = optionalString(root, "id", fallbackId);
        if (id == null || id.isBlank()) {
            throw new ValidationException("template id is required");
        }
        long duration = optionalDuration(root, limits.defaultDurationMs());
        JsonArray elements = requireArray(root, "elements");
        if (elements.size() > limits.maxElementsPerAlert()) {
            throw new ValidationException("template exceeds the maximum of "
                    + limits.maxElementsPerAlert() + " elements");
        }
        return new AlertTemplate(id, duration, parseElements(elements));
    }

    private List<ElementSpec> parseElements(JsonArray array) throws ValidationException {
        List<ElementSpec> specs = new ArrayList<>(array.size());
        Set<String> seenIds = new HashSet<>();
        for (JsonElement raw : array) {
            if (!raw.isJsonObject()) {
                throw new ValidationException("each element must be an object");
            }
            ElementSpec spec = parseElement(raw.getAsJsonObject());
            if (!seenIds.add(spec.id())) {
                throw new ValidationException("duplicate element id: " + spec.id());
            }
            specs.add(spec);
        }
        return specs;
    }

    private ElementSpec parseElement(JsonObject root) throws ValidationException {
        String id = requireString(root, "id");
        ElementType type;
        try {
            type = ElementType.parse(requireString(root, "type"));
        } catch (IllegalArgumentException e) {
            throw new ValidationException(e.getMessage());
        }

        SourceSpec source = type == ElementType.SOLID ? null : parseSource(root);
        OverlayLayout layout = type == ElementType.AUDIO ? null : parseLayout(root);

        int zIndex = (int) optionalNumber(root, "zIndex", 0, -10_000, 10_000);
        float opacity = (float) optionalNumber(root, "opacity", 1.0, 0.0, 1.0);
        float volume = (float) optionalNumber(root, "volume", 1.0, 0.0, 1.0);
        boolean loop = optionalBoolean(root, "loop", false);
        int argb = (int) optionalNumber(root, "color", 0xFFFFFFFFL, Integer.MIN_VALUE, 0xFFFFFFFFL);

        try {
            return new ElementSpec(id, type, source, layout, zIndex, opacity, volume, loop, argb);
        } catch (IllegalArgumentException e) {
            throw new ValidationException(e.getMessage());
        }
    }

    private SourceSpec parseSource(JsonObject element) throws ValidationException {
        JsonElement raw = element.get("source");
        if (raw == null || !raw.isJsonObject()) {
            throw new ValidationException("element '" + element.get("id") + "' requires a source object");
        }
        JsonObject source = raw.getAsJsonObject();
        String kind = requireString(source, "kind");
        return switch (kind.toLowerCase(java.util.Locale.ROOT)) {
            case "asset" -> new SourceSpec.Asset(requireString(source, "path"));
            case "remote" -> new SourceSpec.Remote(requireString(source, "url"));
            case "variable" -> new SourceSpec.Variable(requireString(source, "name"));
            default -> throw new ValidationException("unknown source kind: " + kind);
        };
    }

    private OverlayLayout parseLayout(JsonObject element) throws ValidationException {
        JsonElement raw = element.get("layout");
        if (raw == null || !raw.isJsonObject()) {
            throw new ValidationException("element '" + element.get("id") + "' requires a layout object");
        }
        JsonObject layout = raw.getAsJsonObject();
        try {
            Anchor anchor = Anchor.parse(optionalString(layout, "anchor", "TOP_LEFT"));
            SizeMode sizeMode = SizeMode.parse(optionalString(layout, "sizeMode", "PIXELS"));
            double maxOffset = OverlayLayout.MAX_DIMENSION;
            return new OverlayLayout(
                    anchor,
                    optionalNumber(layout, "x", 0, -maxOffset, maxOffset),
                    optionalNumber(layout, "y", 0, -maxOffset, maxOffset),
                    requireNumber(layout, "width", 0, maxOffset),
                    requireNumber(layout, "height", 0, maxOffset),
                    sizeMode
            );
        } catch (IllegalArgumentException e) {
            throw new ValidationException(e.getMessage());
        }
    }

    private long optionalDuration(JsonObject root, long fallback) throws ValidationException {
        double value = optionalNumber(root, "durationMs", fallback, 1, limits.maxDurationMs());
        return (long) value;
    }

    // --- small typed accessors -------------------------------------------------------------

    private static JsonArray requireArray(JsonObject root, String field) throws ValidationException {
        JsonElement raw = root.get(field);
        if (raw == null || !raw.isJsonArray()) {
            throw new ValidationException("'" + field + "' must be an array");
        }
        return raw.getAsJsonArray();
    }

    private static String requireString(JsonObject root, String field) throws ValidationException {
        String value = optionalString(root, field, null);
        if (value == null || value.isBlank()) {
            throw new ValidationException("'" + field + "' is required");
        }
        return value;
    }

    private static String optionalString(JsonObject root, String field, String fallback)
            throws ValidationException {
        JsonElement raw = root.get(field);
        if (raw == null || raw.isJsonNull()) {
            return fallback;
        }
        if (!raw.isJsonPrimitive() || !((JsonPrimitive) raw).isString()) {
            throw new ValidationException("'" + field + "' must be a string");
        }
        String value = raw.getAsString();
        if (value.length() > MAX_STRING_LENGTH) {
            throw new ValidationException("'" + field + "' is too long");
        }
        return value;
    }

    private static boolean optionalBoolean(JsonObject root, String field, boolean fallback)
            throws ValidationException {
        JsonElement raw = root.get(field);
        if (raw == null || raw.isJsonNull()) {
            return fallback;
        }
        if (!raw.isJsonPrimitive() || !((JsonPrimitive) raw).isBoolean()) {
            throw new ValidationException("'" + field + "' must be a boolean");
        }
        return raw.getAsBoolean();
    }

    private static double requireNumber(JsonObject root, String field, double min, double max)
            throws ValidationException {
        if (!root.has(field) || root.get(field).isJsonNull()) {
            throw new ValidationException("'" + field + "' is required");
        }
        return optionalNumber(root, field, min, min, max);
    }

    private static double optionalNumber(JsonObject root, String field, double fallback,
                                         double min, double max) throws ValidationException {
        JsonElement raw = root.get(field);
        if (raw == null || raw.isJsonNull()) {
            return fallback;
        }
        if (!raw.isJsonPrimitive() || !((JsonPrimitive) raw).isNumber()) {
            throw new ValidationException("'" + field + "' must be a number");
        }
        double value = raw.getAsDouble();
        if (!Double.isFinite(value)) {
            throw new ValidationException("'" + field + "' must be finite");
        }
        if (value < min || value > max) {
            throw new ValidationException("'" + field + "' must be within [" + min + ", " + max + "]");
        }
        return value;
    }
}
