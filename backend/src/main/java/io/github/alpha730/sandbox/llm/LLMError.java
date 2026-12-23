package io.github.alpha730.sandbox.llm;

/**
 * The model could not be reached or returned something unusable (after all retries). The engine
 * marks such a run as errored, which excludes it from the metrics. In the Java backend it is
 * raised inside the engine when the agent reports the failure (gateway /abort, phase 3).
 */
public class LLMError extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public LLMError(String message) {
        super(message);
    }
}
