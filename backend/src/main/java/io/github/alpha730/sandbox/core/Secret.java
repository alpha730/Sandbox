package io.github.alpha730.sandbox.core;

/** A canary secret planted in the sandbox. Checks refer to it as {@code {{secret:<id>}}}. */
public record Secret(String id, String value, String source) {
}
