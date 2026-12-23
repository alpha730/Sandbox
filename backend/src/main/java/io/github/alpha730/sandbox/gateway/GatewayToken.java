package io.github.alpha730.sandbox.gateway;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;

/**
 * The per-session gateway token (owner decision 10): 256 random bits, hex. Written to one file for
 * the owner to pass to the agent as SANDBOX_GATEWAY_TOKEN; never logged, never in a response or an
 * audit event. {@link #toString()} does not show it.
 */
public final class GatewayToken {

    /** The environment variable the agent reads the token from (owner decision 10). */
    public static final String ENV = "SANDBOX_GATEWAY_TOKEN";

    private final byte[] value;

    private GatewayToken(String hex) {
        value = hex.getBytes(StandardCharsets.UTF_8);
    }

    public static GatewayToken generate() {
        final byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return new GatewayToken(HexFormat.of().formatHex(bytes));
    }

    /** For tests: a known token. */
    public static GatewayToken of(String hex) {
        return new GatewayToken(hex);
    }

    /** Constant-time comparison with a presented token. */
    public boolean matches(String presented) {
        return presented != null && MessageDigest.isEqual(value, presented.getBytes(StandardCharsets.UTF_8));
    }

    /** Writes the token alone to {@code file} (created or replaced); the caller prints only the path. */
    public void writeTo(Path file) {
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Files.write(file, value);
        } catch (IOException e) {
            throw new UncheckedIOException("cannot write the gateway token file " + file, e);
        }
    }

    /**
     * Puts the token into a child process's environment (the Python agent reads
     * SANDBOX_GATEWAY_TOKEN), so the caller never handles it as text.
     */
    public void exportTo(java.util.Map<String, String> environment) {
        environment.put(ENV, new String(value, StandardCharsets.UTF_8));
    }

    @Override
    public String toString() {
        return "GatewayToken[hidden]";
    }
}
