package dev.streamoverlay.alert;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import dev.streamoverlay.StreamOverlay;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * Loads {@code templates/*.json} into memory.
 *
 * <p>A malformed template is skipped with a log line rather than aborting the load, so one bad
 * file cannot take every alert offline mid-stream.
 */
public final class AlertTemplateRepository {
    private final Path directory;
    private final AlertSpecParser parser;
    private final Map<String, AlertTemplate> templates = new ConcurrentHashMap<>();

    public AlertTemplateRepository(Path directory, AlertSpecParser parser) {
        this.directory = directory;
        this.parser = parser;
    }

    public Optional<AlertTemplate> find(String id) {
        return Optional.ofNullable(templates.get(id));
    }

    public int size() {
        return templates.size();
    }

    /** Re-reads every template file and atomically replaces the in-memory set. */
    public void reload() {
        Map<String, AlertTemplate> loaded = new ConcurrentHashMap<>();
        if (!Files.isDirectory(directory)) {
            templates.clear();
            return;
        }
        try (Stream<Path> files = Files.list(directory)) {
            files.filter(path -> path.getFileName().toString().endsWith(".json"))
                    .forEach(path -> load(path).ifPresent(t -> loaded.put(t.id(), t)));
        } catch (IOException e) {
            StreamOverlay.LOGGER.error("Could not list the template directory {}", directory, e);
            return;
        }
        templates.clear();
        templates.putAll(loaded);
        StreamOverlay.LOGGER.info("Loaded {} alert template(s)", templates.size());
    }

    private Optional<AlertTemplate> load(Path path) {
        String fileName = path.getFileName().toString();
        String fallbackId = fileName.substring(0, fileName.length() - ".json".length());
        try {
            String json = Files.readString(path, StandardCharsets.UTF_8);
            JsonElement root = JsonParser.parseString(json);
            if (!root.isJsonObject()) {
                throw new JsonSyntaxException("template must be a JSON object");
            }
            return Optional.of(parser.parseTemplate(fallbackId, root.getAsJsonObject()));
        } catch (IOException | JsonSyntaxException | AlertSpecParser.ValidationException e) {
            StreamOverlay.LOGGER.error("Skipping invalid template {}: {}", fileName, e.getMessage());
            return Optional.empty();
        }
    }
}
