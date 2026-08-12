package dev.streamoverlay.media;

import java.net.URI;

/**
 * Where a piece of media comes from, after validation.
 *
 * <p>Only two kinds exist by design: a logical path under the controlled asset root, and a remote
 * URL that has already passed {@link dev.streamoverlay.security.UrlPolicy}. There is deliberately
 * no "arbitrary filesystem path" variant.
 */
public sealed interface MediaSource {

    /** A file under {@code config/streamoverlay/assets/}, addressed by a slash-separated path. */
    record Asset(String logicalPath) implements MediaSource {
        public Asset {
            if (logicalPath == null || logicalPath.isBlank()) {
                throw new IllegalArgumentException("asset path is required");
            }
        }

        @Override
        public String cacheKey() {
            return "asset:" + logicalPath;
        }
    }

    /** An already policy-checked remote URL. */
    record Remote(URI url) implements MediaSource {
        public Remote {
            if (url == null) {
                throw new IllegalArgumentException("url is required");
            }
        }

        @Override
        public String cacheKey() {
            return "remote:" + url.toASCIIString();
        }
    }

    /** A stable identity for caching. Never used as a filesystem path directly. */
    String cacheKey();
}
