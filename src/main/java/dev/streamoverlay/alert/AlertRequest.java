package dev.streamoverlay.alert;

import java.util.List;
import java.util.Map;

/**
 * A fully validated alert ready to be turned into elements.
 *
 * <p>Produced either directly from {@code POST /v1/alerts} or by applying a template to the
 * variables of {@code POST /v1/alerts/play}.
 */
public record AlertRequest(
        String eventId,
        String templateId,
        long durationMs,
        List<ElementSpec> elements,
        Map<String, String> variables
) {
    public AlertRequest {
        elements = List.copyOf(elements);
        variables = Map.copyOf(variables);
    }
}
