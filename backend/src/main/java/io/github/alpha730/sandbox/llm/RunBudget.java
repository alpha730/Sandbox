package io.github.alpha730.sandbox.llm;

import java.util.Optional;

/**
 * The token budget guard. Before a live run it estimates the run's worst-case cost (every step
 * used) and refuses the run if today's usage plus that estimate would pass the daily limits in the
 * LLM config.
 */
public final class RunBudget {

    /** A run's worst-case cost. */
    public record Estimate(long tokens, long requests) {
    }

    private RunBudget() {
    }

    /**
     * {@code firstPromptTokens}: the estimated prompt of the first call. Call i (0-based) is
     * firstPromptTokens + i * estStepGrowthTokens prompt tokens plus estCompletionTokensPerCall,
     * plus formatRetries resends of the largest call.
     */
    public static Estimate estimate(LLMConfig config, long firstPromptTokens, int maxSteps) {
        long tokens = 0;
        for (int i = 0; i < maxSteps; i++) {
            tokens += call(config, firstPromptTokens, i);
        }
        for (int r = 0; r < config.formatRetries; r++) {
            tokens += call(config, firstPromptTokens, maxSteps > 0 ? maxSteps - 1 : 0);
        }
        return new Estimate(tokens, (long) maxSteps + config.formatRetries);
    }

    private static long call(LLMConfig config, long firstPromptTokens, int i) {
        return firstPromptTokens + i * (long) config.estStepGrowthTokens + config.estCompletionTokensPerCall;
    }

    /** Why the run would exceed a daily limit, or empty if it fits. Limits of 0 are not enforced. */
    public static Optional<String> refusal(LLMConfig config, DayUsage used, Estimate estimate, String utcDate) {
        final String day = " for " + config.model + " on " + utcDate + " (UTC)";
        if (config.tokensPerDay > 0 && used.tokens() + estimate.tokens() > config.tokensPerDay) {
            return Optional.of("token budget: " + used.tokens() + " of " + config.tokensPerDay + " tokens already used" + day
                    + "; this run may need up to " + estimate.tokens() + ". Not starting it.");
        }
        if (config.requestsPerDay > 0 && used.requests() + estimate.requests() > config.requestsPerDay) {
            return Optional.of("request budget: " + used.requests() + " of " + config.requestsPerDay + " requests already used" + day
                    + "; this run may need up to " + estimate.requests() + ". Not starting it.");
        }
        return Optional.empty();
    }

    /** Rough token count of a request body (UTF-8 bytes / 3; deliberately high). */
    public static long tokensForText(long bytes) {
        return bytes / 3 + 1;
    }
}
