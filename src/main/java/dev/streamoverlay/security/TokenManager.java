package dev.streamoverlay.security;

import dev.streamoverlay.StreamOverlay;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.EnumSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Owns the bearer token used by the local REST API.
 *
 * <p>The token is generated with {@link SecureRandom} on first run and stored in its own file so
 * it can be shared with an automation tool without handing over the whole config. It is never
 * logged, never returned by {@code /status}, and comparisons are constant time.
 */
public final class TokenManager {
    private static final int TOKEN_BYTES = 32;

    private final Path tokenFile;
    private final AtomicReference<byte[]> token = new AtomicReference<>();

    public TokenManager(Path tokenFile) {
        this.tokenFile = tokenFile;
    }

    /** Loads the existing token, generating and persisting one if the file is missing or empty. */
    public String loadOrCreate() throws IOException {
        if (Files.exists(tokenFile)) {
            String existing = Files.readString(tokenFile, StandardCharsets.UTF_8).trim();
            if (!existing.isEmpty()) {
                token.set(existing.getBytes(StandardCharsets.UTF_8));
                return existing;
            }
        }
        return regenerate();
    }

    /** Generates a fresh token. Any integration using the old one stops working immediately. */
    public String regenerate() throws IOException {
        byte[] raw = new byte[TOKEN_BYTES];
        new SecureRandom().nextBytes(raw);
        String encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);

        Files.writeString(tokenFile, encoded + System.lineSeparator(), StandardCharsets.UTF_8);
        restrictPermissions(tokenFile);

        token.set(encoded.getBytes(StandardCharsets.UTF_8));
        StreamOverlay.LOGGER.info("API token written to {} (value not logged)", tokenFile);
        return encoded;
    }

    /**
     * @param presented the value taken from an {@code Authorization: Bearer} header
     * @return whether it matches the active token
     */
    public boolean matches(String presented) {
        byte[] expected = token.get();
        if (expected == null || presented == null) {
            return false;
        }
        return MessageDigest.isEqual(expected, presented.getBytes(StandardCharsets.UTF_8));
    }

    private static void restrictPermissions(Path file) {
        try {
            Set<PosixFilePermission> ownerOnly =
                    EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE);
            Files.setPosixFilePermissions(file, ownerOnly);
        } catch (IOException | UnsupportedOperationException e) {
            // Windows and some filesystems have no POSIX permissions; the token file still lives
            // inside the user's own .minecraft directory.
            StreamOverlay.LOGGER.debug("Could not restrict permissions on the token file", e);
        }
    }
}
