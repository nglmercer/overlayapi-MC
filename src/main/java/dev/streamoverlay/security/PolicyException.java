package dev.streamoverlay.security;

/**
 * Thrown when untrusted input violates a security policy.
 *
 * <p>The message is safe to log but is deliberately mapped to a generic API error code by the
 * HTTP layer so the caller cannot use it to probe the local network.
 */
public class PolicyException extends Exception {
    public PolicyException(String message) {
        super(message);
    }
}
