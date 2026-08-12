package dev.streamoverlay.security;

import dev.streamoverlay.config.ModConfig;

import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.Locale;

/**
 * Scheme, host and destination-address policy for remote media URLs.
 *
 * <p>Applied both to the URL supplied by the caller and to every redirect target, because a
 * permitted public host can otherwise redirect a download straight at a loopback or metadata
 * address (SSRF).
 */
public final class UrlPolicy {
    /** Guards against pathological URLs before any parsing or DNS work happens. */
    public static final int MAX_URL_LENGTH = 2048;

    private final ModConfig.Media config;
    private final HostResolver resolver;

    /** Indirection so tests can exercise the address rules without real DNS. */
    @FunctionalInterface
    public interface HostResolver {
        InetAddress[] resolve(String host) throws UnknownHostException;
    }

    public UrlPolicy(ModConfig.Media config) {
        this(config, InetAddress::getAllByName);
    }

    public UrlPolicy(ModConfig.Media config, HostResolver resolver) {
        this.config = config;
        this.resolver = resolver;
    }

    /**
     * Validates a caller-supplied URL string.
     *
     * @return the parsed URI, guaranteed to have an allowed scheme and a permitted destination
     * @throws PolicyException if any rule rejects it
     */
    public URI check(String rawUrl) throws PolicyException {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new PolicyException("url is empty");
        }
        if (rawUrl.length() > MAX_URL_LENGTH) {
            throw new PolicyException("url exceeds " + MAX_URL_LENGTH + " characters");
        }

        URI uri;
        try {
            uri = new URI(rawUrl);
        } catch (URISyntaxException e) {
            throw new PolicyException("url is not a valid URI");
        }
        return check(uri);
    }

    public URI check(URI uri) throws PolicyException {
        if (!uri.isAbsolute()) {
            throw new PolicyException("url must be absolute");
        }

        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        switch (scheme) {
            case "https" -> {
                if (!config.allowRemoteHttps()) {
                    throw new PolicyException("https media is disabled");
                }
            }
            case "http" -> {
                if (!config.allowRemoteHttp()) {
                    throw new PolicyException("http media is disabled; use https");
                }
            }
            // file/jar/data/javascript/ftp and anything else are never reachable from the API.
            default -> throw new PolicyException("url scheme '" + scheme + "' is not allowed");
        }

        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new PolicyException("url has no host");
        }
        String normalizedHost = host.toLowerCase(Locale.ROOT);

        if (!config.allowedHosts().isEmpty() && !hostAllowed(normalizedHost)) {
            throw new PolicyException("host is not on the allow list");
        }

        if (!config.allowPrivateNetworks()) {
            checkDestinationAddresses(normalizedHost);
        }
        return uri;
    }

    /** Exact host match, or a subdomain of an entry written as {@code .example.com}. */
    private boolean hostAllowed(String host) {
        for (String allowed : config.allowedHosts()) {
            String entry = allowed.toLowerCase(Locale.ROOT).trim();
            if (entry.isEmpty()) {
                continue;
            }
            if (entry.startsWith(".")) {
                if (host.endsWith(entry) || host.equals(entry.substring(1))) {
                    return true;
                }
            } else if (host.equals(entry)) {
                return true;
            }
        }
        return false;
    }

    private void checkDestinationAddresses(String host) throws PolicyException {
        InetAddress[] addresses;
        try {
            addresses = resolver.resolve(host);
        } catch (UnknownHostException e) {
            throw new PolicyException("host could not be resolved");
        }
        if (addresses.length == 0) {
            throw new PolicyException("host resolved to no addresses");
        }
        // Every A/AAAA record must be public: a single private answer is enough to abuse.
        for (InetAddress address : addresses) {
            if (isBlockedAddress(address)) {
                throw new PolicyException("host resolves to a non-public address");
            }
        }
    }

    /**
     * Blocks loopback, link-local (which covers the 169.254.169.254 cloud metadata endpoint),
     * site-local/RFC1918, multicast, wildcard and IPv4-mapped private addresses.
     */
    public static boolean isBlockedAddress(InetAddress address) {
        if (address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isAnyLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = address.getAddress();
        if (bytes.length == 4) {
            int first = bytes[0] & 0xFF;
            int second = bytes[1] & 0xFF;
            // 100.64.0.0/10 carrier-grade NAT and 192.0.0.0/24 IETF protocol assignments.
            if (first == 100 && second >= 64 && second <= 127) {
                return true;
            }
            return first == 192 && second == 0 && (bytes[2] & 0xFF) == 0;
        }
        if (bytes.length == 16) {
            // fc00::/7 unique local addresses are not covered by isSiteLocalAddress().
            return (bytes[0] & 0xFE) == 0xFC;
        }
        return false;
    }
}
