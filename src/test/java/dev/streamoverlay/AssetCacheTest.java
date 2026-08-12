package dev.streamoverlay;

import dev.streamoverlay.cache.AssetCache;
import dev.streamoverlay.config.ModConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AssetCacheTest {

    private static ModConfig.Cache config(long maxBytes, int maxEntries, int maxAgeDays) {
        return new ModConfig.Cache(true, maxBytes, maxEntries, maxAgeDays, 8).validated();
    }

    @Test
    void storesAndReturnsBytes(@TempDir Path dir) {
        AssetCache cache = new AssetCache(dir, config(1024 * 1024, 100, 30));
        byte[] data = "avatar".getBytes();

        cache.put("remote:https://cdn.example/a.png", data);

        assertArrayEquals(data, cache.get("remote:https://cdn.example/a.png").orElseThrow());
        assertTrue(cache.get("remote:https://cdn.example/other.png").isEmpty());
    }

    @Test
    void keysAreHashedSoUrlsNeverBecomeFileNames(@TempDir Path dir) throws IOException {
        AssetCache cache = new AssetCache(dir, config(1024 * 1024, 100, 30));
        cache.put("remote:https://cdn.example/../../escape.png", new byte[]{1});

        try (var files = Files.list(dir)) {
            files.forEach(file -> {
                String name = file.getFileName().toString();
                assertTrue(name.matches("[0-9a-f]{64}\\.bin"), "unexpected cache file name: " + name);
            });
        }
    }

    @Test
    void evictsTheLeastRecentlyUsedEntriesOverTheEntryBudget(@TempDir Path dir) throws IOException {
        AssetCache cache = new AssetCache(dir, config(1024 * 1024, 2, 30));

        cache.put("a", new byte[]{1});
        age(cache.fileFor("a"), 3);
        cache.put("b", new byte[]{2});
        age(cache.fileFor("b"), 2);
        cache.put("c", new byte[]{3});

        assertTrue(cache.get("a").isEmpty(), "the oldest entry must be evicted first");
        assertTrue(cache.get("b").isPresent());
        assertTrue(cache.get("c").isPresent());
        assertEquals(2, cache.entryCount());
    }

    @Test
    void evictsOverTheByteBudget(@TempDir Path dir) throws IOException {
        AssetCache cache = new AssetCache(dir, config(1024 * 1024 + 10, 100, 30));

        cache.put("a", new byte[600 * 1024]);
        age(cache.fileFor("a"), 2);
        cache.put("b", new byte[600 * 1024]);

        assertTrue(cache.get("a").isEmpty());
        assertTrue(cache.get("b").isPresent());
    }

    @Test
    void evictsEntriesOlderThanTheMaximumAge(@TempDir Path dir) throws IOException {
        AssetCache cache = new AssetCache(dir, config(1024 * 1024, 100, 1));

        cache.put("old", new byte[]{1});
        age(cache.fileFor("old"), 5);
        cache.evict();

        assertTrue(cache.get("old").isEmpty());
    }

    @Test
    void aDisabledCacheStoresNothing(@TempDir Path dir) {
        AssetCache cache = new AssetCache(dir,
                new ModConfig.Cache(false, 1024 * 1024, 100, 30, 8).validated());

        cache.put("a", new byte[]{1});
        assertTrue(cache.get("a").isEmpty());
    }

    @Test
    void entriesLargerThanTheWholeBudgetAreNotStored(@TempDir Path dir) {
        AssetCache cache = new AssetCache(dir, config(1024 * 1024, 100, 30));
        cache.put("huge", new byte[2 * 1024 * 1024]);

        assertTrue(cache.get("huge").isEmpty());
        assertEquals(0, cache.entryCount());
    }

    @Test
    void clearRemovesEverything(@TempDir Path dir) {
        AssetCache cache = new AssetCache(dir, config(1024 * 1024, 100, 30));
        cache.put("a", new byte[]{1});
        cache.put("b", new byte[]{2});

        cache.clear();
        assertEquals(0, cache.entryCount());
        assertFalse(cache.get("a").isPresent());
    }

    private static void age(Path file, int days) throws IOException {
        Files.setLastModifiedTime(file,
                FileTime.from(Instant.now().minus(days, ChronoUnit.DAYS)));
    }
}
