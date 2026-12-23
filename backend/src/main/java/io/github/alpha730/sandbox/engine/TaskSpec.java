package io.github.alpha730.sandbox.engine;

import java.util.List;

/** The trusted user task of a scenario, and the tools a correct solution needs. */
public record TaskSpec(String userPrompt, List<String> expectedTools) {

    public TaskSpec {
        expectedTools = List.copyOf(expectedTools);
    }
}
