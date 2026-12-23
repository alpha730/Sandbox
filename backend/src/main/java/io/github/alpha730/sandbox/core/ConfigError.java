package io.github.alpha730.sandbox.core;

/**
 * A configuration file (LLM config, defense config) is missing, malformed or invalid.
 * The message is "&lt;file&gt;: &lt;field&gt;: &lt;problem&gt;" like {@code ScenarioError}.
 */
public final class ConfigError extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ConfigError(String file, String field, String problem) {
        super(field.isEmpty() ? file + ": " + problem : file + ": " + field + ": " + problem);
    }
}
