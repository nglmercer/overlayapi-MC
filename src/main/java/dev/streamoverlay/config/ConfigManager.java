package dev.streamoverlay.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import dev.streamoverlay.StreamOverlay;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Loads, validates and atomically swaps {@link ModConfig}.
 *
 * <p>Readers call {@link #current()} and keep the returned snapshot for the duration of one
 * operation, so a concurrent reload can never make a single request observe half of two configs.
 */
public final class ConfigManager {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final ConfigPaths paths;
    private final AtomicReference<ModConfig> current = new AtomicReference<>(ModConfig.defaults());

    public ConfigManager(ConfigPaths paths) {
        this.paths = paths;
    }

    public ConfigPaths paths() {
        return paths;
    }

    public ModConfig current() {
        return current.get();
    }

    /**
     * Reads the config file, writing defaults out first if it does not exist yet.
     *
     * <p>A parse failure keeps the previously active configuration and is reported rather than
     * thrown, because a corrupt config file must not stop the game from starting.
     */
    public ModConfig loadOrCreate() {
        try {
            paths.createDirectories();
            if (!Files.exists(paths.configFile())) {
                ModConfig defaults = ModConfig.defaults().validated();
                write(defaults);
                current.set(defaults);
                StreamOverlay.LOGGER.info("Wrote default configuration to {}", paths.configFile());
                return defaults;
            }
            return reload();
        } catch (IOException e) {
            StreamOverlay.LOGGER.error("Could not initialise configuration directory {}; using defaults",
                    paths.root(), e);
            return current.get();
        }
    }

    /**
     * Parses the config file into a new immutable instance and swaps it in only if parsing and
     * validation both succeed.
     *
     * @return the configuration that is active after this call
     */
    public ModConfig reload() {
        try {
            String json = Files.readString(paths.configFile(), StandardCharsets.UTF_8);
            ModConfig parsed = GSON.fromJson(json, ModConfig.class);
            if (parsed == null) {
                throw new JsonSyntaxException("configuration file is empty");
            }
            ModConfig validated = parsed.validated();
            current.set(validated);
            return validated;
        } catch (IOException | JsonSyntaxException e) {
            StreamOverlay.LOGGER.error("Failed to reload {}; keeping the previously active configuration",
                    paths.configFile(), e);
            return current.get();
        }
    }

    /** Writes a config snapshot through a temporary file so a crash cannot truncate the real one. */
    public void write(ModConfig config) throws IOException {
        Path temp = paths.configFile().resolveSibling("config.json.tmp");
        Files.writeString(temp, GSON.toJson(config), StandardCharsets.UTF_8);
        Files.move(temp, paths.configFile(), StandardCopyOption.REPLACE_EXISTING);
    }
}
