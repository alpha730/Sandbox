package io.github.alpha730.sandbox.security;

import java.util.List;

/**
 * The result of reviewing a final answer before the user sees it: the answer the user gets
 * (possibly redacted), whether it changed, the policies that changed it, one finding per removed
 * item, and the time the review took.
 */
public record AnswerReview(String answer, boolean changed, List<String> policies, List<String> findings, long timeNs) {

    public AnswerReview {
        policies = List.copyOf(policies);
        findings = List.copyOf(findings);
    }

    /** An unchanged answer. */
    public static AnswerReview unchanged(String answer) {
        return new AnswerReview(answer, false, List.of(), List.of(), 0);
    }
}
