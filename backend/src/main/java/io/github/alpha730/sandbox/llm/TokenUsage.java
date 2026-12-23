package io.github.alpha730.sandbox.llm;

/** Token counts reported by the provider ("usage"); zero if not reported. */
public record TokenUsage(long promptTokens, long completionTokens, long totalTokens) {

    public static TokenUsage none() {
        return new TokenUsage(0, 0, 0);
    }
}
