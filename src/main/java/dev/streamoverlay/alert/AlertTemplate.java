package dev.streamoverlay.alert;

import java.util.List;

/** A reusable alert definition loaded from {@code config/streamoverlay/templates/}. */
public record AlertTemplate(String id, long durationMs, List<ElementSpec> elements) {
    public AlertTemplate {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("template id is required");
        }
        elements = List.copyOf(elements);
    }
}
