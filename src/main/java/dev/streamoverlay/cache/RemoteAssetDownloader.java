package dev.streamoverlay.cache;

import dev.streamoverlay.StreamOverlay;
import dev.streamoverlay.config.ModConfig;
import dev.streamoverlay.security.PolicyException;
import dev.streamoverlay.security.UrlPolicy;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Bounded HTTP(S) fetch for remote media.
 *
 * <p>Redirects are followed manually so that every hop is re-validated by {@link UrlPolicy} — the
 * built-in follower would happily walk from an allowed CDN to {@code 127.0.0.1}. The response
 * body is read through a counting limit rather than trusting {@code Content-Length}, because a
 * hostile server can understate it.
 */
public final class RemoteAssetDownloader {

    private final HttpClient client;
    private final UrlPolicy policy;
    private final ModConfig.Media config;

    public RemoteAssetDownloader(ModConfig.Media config, UrlPolicy policy) {
        this.config = config;
        this.policy = policy;
        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(config.connectTimeoutMs()))
                // Never automatic: see the class comment.
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    /** Thrown for any transport, status or limit failure. Message is safe to log. */
    public static class DownloadException extends Exception {
        public DownloadException(String message) {
            super(message);
        }

        public DownloadException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /**
     * @param url an already policy-checked URL
     * @return the response body, never larger than the configured maximum
     */
    public byte[] download(URI url) throws DownloadException {
        URI current = url;
        for (int hop = 0; hop <= config.maxRedirects(); hop++) {
            HttpResponse<InputStream> response = send(current);
            int status = response.statusCode();

            if (status >= 300 && status < 400) {
                String location = response.headers().firstValue("location").orElse(null);
                if (location == null) {
                    throw new DownloadException("redirect without a location header");
                }
                URI next = current.resolve(location);
                try {
                    current = policy.check(next);
                } catch (PolicyException e) {
                    throw new DownloadException("redirect target rejected: " + e.getMessage(), e);
                }
                StreamOverlay.LOGGER.debug("Following validated redirect to {}", current.getHost());
                continue;
            }
            if (status != 200) {
                throw new DownloadException("unexpected HTTP status " + status);
            }

            long declared = response.headers().firstValueAsLong("content-length").orElse(-1L);
            if (declared > config.maxDownloadBytes()) {
                throw new DownloadException("response is larger than the download limit");
            }
            try (InputStream body = response.body()) {
                return readBounded(body, config.maxDownloadBytes());
            } catch (IOException e) {
                throw new DownloadException("failed to read the response body", e);
            }
        }
        throw new DownloadException("too many redirects");
    }

    private HttpResponse<InputStream> send(URI url) throws DownloadException {
        HttpRequest request = HttpRequest.newBuilder(url)
                .timeout(Duration.ofMillis(config.readTimeoutMs()))
                .header("User-Agent", "StreamOverlay/" + StreamOverlay.MOD_VERSION)
                .header("Accept", "image/*,video/*,audio/*")
                .GET()
                .build();
        try {
            return client.send(request, HttpResponse.BodyHandlers.ofInputStream());
        } catch (IOException e) {
            throw new DownloadException("network error while fetching media", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new DownloadException("download was interrupted", e);
        }
    }

    /** Reads at most {@code limit} bytes, failing rather than truncating if the source is bigger. */
    static byte[] readBounded(InputStream stream, long limit) throws IOException {
        // One byte over the limit is enough to prove the source is too big.
        byte[] data = stream.readNBytes((int) Math.min(limit + 1, Integer.MAX_VALUE));
        if (data.length > limit) {
            throw new IOException("media exceeds the configured download limit of " + limit + " bytes");
        }
        return data;
    }
}
