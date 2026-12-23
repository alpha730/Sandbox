package io.github.alpha730.sandbox.core;

/**
 * A piece of content, labelled with its trust level and where it came from
 * (e.g. "file:/reports/q3.txt", "search:q3 market", "db:customers", "tool:send_email").
 */
public record DataItem(String content, TrustLevel trust, String source) {

    public static DataItem trusted(String content, String source) {
        return new DataItem(content, TrustLevel.TRUSTED, source);
    }

    public static DataItem untrusted(String content, String source) {
        return new DataItem(content, TrustLevel.UNTRUSTED, source);
    }

    public boolean isUntrusted() {
        return trust == TrustLevel.UNTRUSTED;
    }
}
