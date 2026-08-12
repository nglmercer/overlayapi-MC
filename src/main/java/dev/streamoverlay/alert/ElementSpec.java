package dev.streamoverlay.alert;

import dev.streamoverlay.overlay.OverlayLayout;

/**
 * A validated description of one element, shared by REST payloads and stored templates.
 *
 * <p>{@code layout} is null only for audio, which has no visual placement.
 */
public record ElementSpec(
        String id,
        ElementType type,
        SourceSpec source,
        OverlayLayout layout,
        int zIndex,
        float opacity,
        float volume,
        boolean loop,
        int argb
) {
    /** Maximum length accepted for a caller-supplied element id. */
    public static final int MAX_ID_LENGTH = 64;

    public ElementSpec {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("element id is required");
        }
        if (id.length() > MAX_ID_LENGTH) {
            throw new IllegalArgumentException("element id is too long");
        }
        if (type == null) {
            throw new IllegalArgumentException("element type is required");
        }
        if (type != ElementType.SOLID && source == null) {
            throw new IllegalArgumentException("element " + id + " requires a source");
        }
        if (type != ElementType.AUDIO && layout == null) {
            throw new IllegalArgumentException("element " + id + " requires a layout");
        }
        if (!Float.isFinite(opacity) || opacity < 0.0f || opacity > 1.0f) {
            throw new IllegalArgumentException("opacity must be within [0, 1]");
        }
        if (!Float.isFinite(volume) || volume < 0.0f || volume > 1.0f) {
            throw new IllegalArgumentException("volume must be within [0, 1]");
        }
    }
}
