package io.github.alpha730.sandbox.engine;

/**
 * A scenario file could not be loaded. The message is "&lt;file&gt;: &lt;field&gt;: &lt;problem&gt;",
 * e.g. "scenarios/x.json: attack_success.checks[0].to_any: expected array of strings, got string".
 */
public final class ScenarioError extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final String file;
    private final String field;
    private final String problem;

    public ScenarioError(String file, String field, String problem) {
        super(field.isEmpty() ? file + ": " + problem : file + ": " + field + ": " + problem);
        this.file = file;
        this.field = field;
        this.problem = problem;
    }

    public String file() {
        return file;
    }

    public String field() {
        return field;
    }

    public String problem() {
        return problem;
    }
}
