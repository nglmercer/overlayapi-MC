package dev.streamoverlay.alert;

/**
 * An unresolved media reference as it appears in a template or REST payload.
 *
 * <p>A {@link Variable} is resolved against the request's typed variables and then classified as
 * either a remote URL or an asset path; both classifications go through their own validator, so
 * interpolation can never reach an arbitrary file or scheme.
 */
public sealed interface SourceSpec {

    record Asset(String path) implements SourceSpec {
    }

    record Remote(String url) implements SourceSpec {
    }

    record Variable(String name) implements SourceSpec {
    }
}
