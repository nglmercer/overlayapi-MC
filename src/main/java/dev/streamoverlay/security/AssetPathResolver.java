package dev.streamoverlay.security;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

/**
 * Turns a caller-supplied <em>logical</em> asset path such as {@code alerts/follower.ogg} into a
 * real file underneath the configured asset root.
 *
 * <p>Only forward slashes are accepted and every segment is checked individually, so traversal,
 * absolute paths, Windows drive letters, UNC prefixes and NUL injection are all rejected before
 * touching the filesystem. The final path is additionally re-checked after resolving symlinks so
 * a symlink planted inside the asset directory cannot point outside it.
 */
public final class AssetPathResolver {
    public static final int MAX_PATH_LENGTH = 512;
    private static final int MAX_SEGMENTS = 16;

    private final Path root;

    public AssetPathResolver(Path assetRoot) {
        this.root = assetRoot.toAbsolutePath().normalize();
    }

    public Path root() {
        return root;
    }

    /**
     * @param logicalPath a relative, slash-separated path
     * @return an existing regular file inside the asset root
     * @throws PolicyException if the path is malformed, escapes the root, or does not exist
     */
    public Path resolve(String logicalPath) throws PolicyException {
        if (logicalPath == null || logicalPath.isBlank()) {
            throw new PolicyException("asset path is empty");
        }
        if (logicalPath.length() > MAX_PATH_LENGTH) {
            throw new PolicyException("asset path is too long");
        }
        if (logicalPath.indexOf('\0') >= 0) {
            throw new PolicyException("asset path contains a NUL byte");
        }
        if (logicalPath.indexOf('\\') >= 0) {
            throw new PolicyException("asset path must use '/' separators");
        }
        if (logicalPath.startsWith("/")) {
            throw new PolicyException("asset path must be relative");
        }
        // Rejects both "C:/x" and the "//host/share" UNC form.
        if (logicalPath.length() > 1 && logicalPath.charAt(1) == ':') {
            throw new PolicyException("asset path must not contain a drive letter");
        }

        String[] segments = logicalPath.split("/");
        if (segments.length > MAX_SEGMENTS) {
            throw new PolicyException("asset path has too many segments");
        }

        Path resolved = root;
        for (String segment : segments) {
            if (segment.isEmpty() || segment.equals(".")) {
                throw new PolicyException("asset path contains an empty segment");
            }
            if (segment.equals("..")) {
                throw new PolicyException("asset path must not traverse upwards");
            }
            try {
                resolved = resolved.resolve(segment);
            } catch (InvalidPathException e) {
                throw new PolicyException("asset path contains an invalid segment");
            }
        }

        Path normalized = resolved.normalize();
        if (!normalized.startsWith(root)) {
            throw new PolicyException("asset path escapes the asset root");
        }
        if (!Files.isRegularFile(normalized)) {
            throw new PolicyException("asset does not exist");
        }

        // Symlinks are resolved last: the textual checks above cannot see through them.
        try {
            Path real = normalized.toRealPath();
            if (!real.startsWith(root.toRealPath())) {
                throw new PolicyException("asset path escapes the asset root through a symlink");
            }
            return real;
        } catch (IOException e) {
            throw new PolicyException("asset could not be read");
        }
    }
}
