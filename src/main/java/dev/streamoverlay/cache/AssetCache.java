package dev.streamoverlay.cache;

import dev.streamoverlay.StreamOverlay;
import dev.streamoverlay.config.ModConfig;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * On-disk cache for downloaded compressed bytes (avatars in particular).
 *
 * <p>Keys are hashed, never used as paths, so a URL can never steer a write outside the cache
 * directory. Eviction is by age first, then least-recently-used until both the byte and entry
 * budgets are satisfied. This is intentionally separate from the GPU texture cache: the same
 * avatar may be on disk while its texture has already been released.
 */
public final class AssetCache {
    private final Path directory;
    private final ModConfig.Cache config;

    public AssetCache(Path directory, ModConfig.Cache config) {
        this.directory = directory;
        this.config = config;
    }

    /** Returns the cached bytes for a key, refreshing its LRU timestamp on a hit. */
    public Optional<byte[]> get(String key) {
        if (!config.enabled()) {
            return Optional.empty();
        }
        Path file = fileFor(key);
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        try {
            byte[] data = Files.readAllBytes(file);
            Files.setLastModifiedTime(file, FileTime.from(Instant.now()));
            return Optional.of(data);
        } catch (IOException e) {
            StreamOverlay.LOGGER.debug("Cache read failed for a key; treating it as a miss", e);
            return Optional.empty();
        }
    }

    /** Stores bytes under a key. Failures are logged and ignored: the cache is an optimisation. */
    public void put(String key, byte[] data) {
        if (!config.enabled() || data.length > config.maxDiskBytes()) {
            return;
        }
        try {
            Files.createDirectories(directory);
            Path target = fileFor(key);
            Path temp = target.resolveSibling(target.getFileName() + ".tmp");
            Files.write(temp, data);
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            evict();
        } catch (IOException e) {
            StreamOverlay.LOGGER.debug("Cache write failed for a key", e);
        }
    }

    /**
     * Applies the age, byte and entry budgets.
     *
     * <p>Called after writes rather than on a timer so the cache never grows between sessions,
     * and never from the render thread.
     */
    public void evict() {
        try (Stream<Path> stream = Files.list(directory)) {
            List<Path> entries = new ArrayList<>(stream.filter(Files::isRegularFile).toList());

            Instant cutoff = Instant.now().minus(Duration.ofDays(config.maxAgeDays()));
            entries.removeIf(path -> {
                if (lastModified(path).isBefore(cutoff)) {
                    delete(path);
                    return true;
                }
                return false;
            });

            entries.sort(Comparator.comparing(AssetCache::lastModified));

            long totalBytes = 0;
            for (Path path : entries) {
                totalBytes += size(path);
            }

            int index = 0;
            while (index < entries.size()
                    && (totalBytes > config.maxDiskBytes() || entries.size() - index > config.maxEntries())) {
                Path oldest = entries.get(index++);
                totalBytes -= size(oldest);
                delete(oldest);
            }
        } catch (IOException | UncheckedIOException e) {
            StreamOverlay.LOGGER.debug("Cache eviction pass failed", e);
        }
    }

    public int entryCount() {
        try (Stream<Path> stream = Files.list(directory)) {
            return (int) stream.filter(Files::isRegularFile).count();
        } catch (IOException e) {
            return 0;
        }
    }

    public void clear() {
        try (Stream<Path> stream = Files.list(directory)) {
            stream.filter(Files::isRegularFile).forEach(AssetCache::delete);
        } catch (IOException e) {
            StreamOverlay.LOGGER.debug("Cache clear failed", e);
        }
    }

    /** Hashes the key so arbitrary URLs can never become arbitrary filenames. */
    public Path fileFor(String key) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(key.getBytes(StandardCharsets.UTF_8));
            return directory.resolve(HexFormat.of().formatHex(hash) + ".bin");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required but unavailable", e);
        }
    }

    private static Instant lastModified(Path path) {
        try {
            return Files.getLastModifiedTime(path).toInstant();
        } catch (IOException e) {
            return Instant.EPOCH;
        }
    }

    private static long size(Path path) {
        try {
            return Files.size(path);
        } catch (IOException e) {
            return 0L;
        }
    }

    private static void delete(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException e) {
            StreamOverlay.LOGGER.debug("Could not evict a cache entry", e);
        }
    }
}
