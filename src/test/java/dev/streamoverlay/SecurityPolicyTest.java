package dev.streamoverlay;

import dev.streamoverlay.config.ModConfig;
import dev.streamoverlay.security.AssetPathResolver;
import dev.streamoverlay.security.PolicyException;
import dev.streamoverlay.security.TokenManager;
import dev.streamoverlay.security.UrlPolicy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SecurityPolicyTest {

    private static ModConfig.Media media() {
        return ModConfig.defaults().validated().media();
    }

    private static UrlPolicy policyResolvingTo(ModConfig.Media config, String address) {
        return new UrlPolicy(config, host -> new InetAddress[]{InetAddress.getByName(address)});
    }

    // --- URL policy -------------------------------------------------------------------------

    @Test
    void httpsToAPublicAddressIsAllowed() throws Exception {
        UrlPolicy policy = policyResolvingTo(media(), "93.184.216.34");
        assertEquals("cdn.example", policy.check("https://cdn.example/a.png").getHost());
    }

    @Test
    void nonHttpSchemesAreRejected() {
        UrlPolicy policy = policyResolvingTo(media(), "93.184.216.34");
        for (String url : List.of("file:///etc/passwd", "jar:file:///x!/y", "data:image/png;base64,AA",
                "javascript:alert(1)", "ftp://example.com/a.png")) {
            assertThrows(PolicyException.class, () -> policy.check(url), url + " must be rejected");
        }
    }

    @Test
    void plainHttpIsRejectedUnlessExplicitlyEnabled() throws Exception {
        assertThrows(PolicyException.class,
                () -> policyResolvingTo(media(), "93.184.216.34").check("http://cdn.example/a.png"));

        ModConfig.Media permissive = new ModConfig.Media(true, true, false, List.of(), 1024, 1024,
                64, 64, 1, 1, 1000, 1000, 1).validated();
        assertEquals("cdn.example",
                policyResolvingTo(permissive, "93.184.216.34").check("http://cdn.example/a.png").getHost());
    }

    @Test
    void hostsResolvingIntoPrivateRangesAreRejected() {
        // The SSRF case: a public-looking name whose DNS answer points back at the machine.
        for (String address : List.of("127.0.0.1", "10.0.0.5", "192.168.1.4", "172.16.9.9",
                "169.254.169.254", "100.64.0.1")) {
            UrlPolicy policy = policyResolvingTo(media(), address);
            assertThrows(PolicyException.class, () -> policy.check("https://evil.example/a.png"),
                    address + " must be rejected");
        }
    }

    @Test
    void privateAddressesAreReachableOnlyWhenExplicitlyAllowed() throws Exception {
        ModConfig.Media permissive = new ModConfig.Media(true, false, true, List.of(), 1024, 1024,
                64, 64, 1, 1, 1000, 1000, 1).validated();
        assertEquals("internal.example",
                policyResolvingTo(permissive, "10.0.0.5").check("https://internal.example/a.png").getHost());
    }

    @Test
    void theAllowListRestrictsHostsAndSupportsSubdomains() throws Exception {
        ModConfig.Media restricted = new ModConfig.Media(true, false, false,
                List.of("cdn.example", ".images.example"), 1024, 1024, 64, 64, 1, 1, 1000, 1000, 1)
                .validated();
        UrlPolicy policy = policyResolvingTo(restricted, "93.184.216.34");

        assertEquals("cdn.example", policy.check("https://cdn.example/a.png").getHost());
        assertEquals("eu.images.example", policy.check("https://eu.images.example/a.png").getHost());
        assertThrows(PolicyException.class, () -> policy.check("https://other.example/a.png"));
    }

    @Test
    void oversizedUrlsAreRejectedBeforeAnyResolution() {
        UrlPolicy policy = policyResolvingTo(media(), "93.184.216.34");
        String huge = "https://cdn.example/" + "a".repeat(UrlPolicy.MAX_URL_LENGTH);
        assertThrows(PolicyException.class, () -> policy.check(huge));
    }

    @Test
    void blockedAddressClassificationCoversIpv6UniqueLocal() throws Exception {
        assertTrue(UrlPolicy.isBlockedAddress(InetAddress.getByName("fd00::1")));
        assertFalse(UrlPolicy.isBlockedAddress(InetAddress.getByName("2606:2800:220:1::1")));
    }

    // --- asset paths ------------------------------------------------------------------------

    @Test
    void logicalPathsResolveInsideTheAssetRoot(@TempDir Path root) throws Exception {
        Files.createDirectories(root.resolve("alerts"));
        Path asset = Files.writeString(root.resolve("alerts/follower.ogg"), "x");

        AssetPathResolver resolver = new AssetPathResolver(root);
        assertEquals(asset.toRealPath(), resolver.resolve("alerts/follower.ogg"));
    }

    @Test
    void traversalAndAbsolutePathsAreRejected(@TempDir Path root) throws IOException {
        Files.createDirectories(root.resolve("alerts"));
        Files.writeString(root.resolve("alerts/follower.ogg"), "x");
        Files.writeString(root.getParent().resolve("outside.txt"), "secret");

        AssetPathResolver resolver = new AssetPathResolver(root);
        for (String path : List.of("../outside.txt", "alerts/../../outside.txt", "/etc/passwd",
                "C:/windows/system32/x.dll", "alerts\\follower.ogg", "//host/share/x",
                "alerts//follower.ogg", "./alerts/follower.ogg")) {
            assertThrows(PolicyException.class, () -> resolver.resolve(path), path + " must be rejected");
        }
    }

    @Test
    void symlinksPointingOutsideTheRootAreRejected(@TempDir Path root) throws Exception {
        Path secret = Files.writeString(root.getParent().resolve("secret.txt"), "secret");
        Path link = root.resolve("link.ogg");
        try {
            Files.createSymbolicLink(link, secret);
        } catch (UnsupportedOperationException | IOException e) {
            return; // Filesystem does not support symlinks; nothing to assert.
        }
        assertThrows(PolicyException.class, () -> new AssetPathResolver(root).resolve("link.ogg"));
    }

    @Test
    void missingAssetsAreRejectedRatherThanReturningAPath(@TempDir Path root) {
        assertThrows(PolicyException.class, () -> new AssetPathResolver(root).resolve("nope.png"));
    }

    // --- tokens ------------------------------------------------------------------------------

    @Test
    void tokensArePersistedAndCompared(@TempDir Path root) throws IOException {
        TokenManager tokens = new TokenManager(root.resolve("token.txt"));
        String first = tokens.loadOrCreate();

        assertTrue(tokens.matches(first));
        assertFalse(tokens.matches("wrong"));
        assertFalse(tokens.matches(null));
        // Reloading must return the same value rather than rotating it.
        assertEquals(first, new TokenManager(root.resolve("token.txt")).loadOrCreate());
    }

    @Test
    void regeneratingInvalidatesThePreviousToken(@TempDir Path root) throws IOException {
        TokenManager tokens = new TokenManager(root.resolve("token.txt"));
        String first = tokens.loadOrCreate();
        String second = tokens.regenerate();

        assertNotEquals(first, second);
        assertFalse(tokens.matches(first));
        assertTrue(tokens.matches(second));
    }
}
