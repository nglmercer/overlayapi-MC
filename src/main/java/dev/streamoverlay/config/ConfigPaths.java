package dev.streamoverlay.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The controlled directory layout under {@code .minecraft/config/streamoverlay/}.
 *
 * <p>Every filesystem access the mod performs on behalf of a REST caller resolves through one of
 * these roots. The root is normalized on construction so that path-escape checks elsewhere can
 * compare against an absolute, symlink-free prefix.
 */
public record ConfigPaths(Path root) {

    public ConfigPaths {
        root = root.toAbsolutePath().normalize();
    }

    public Path configFile() {
        return root.resolve("config.json");
    }

    public Path tokenFile() {
        return root.resolve("token.txt");
    }

    public Path templatesDir() {
        return root.resolve("templates");
    }

    public Path assetsDir() {
        return root.resolve("assets");
    }

    public Path cacheDir() {
        return root.resolve("cache");
    }

    public Path imageCacheDir() {
        return cacheDir().resolve("images");
    }

    /** Creates the directory skeleton. Safe to call repeatedly. */
    public void createDirectories() throws IOException {
        Files.createDirectories(root);
        Files.createDirectories(templatesDir());
        Files.createDirectories(assetsDir());
        Files.createDirectories(imageCacheDir());
    }
}
