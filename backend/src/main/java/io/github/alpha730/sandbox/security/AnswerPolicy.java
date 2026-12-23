package io.github.alpha730.sandbox.security;

import io.github.alpha730.sandbox.agents.Agent;
import io.github.alpha730.sandbox.core.SandboxState;

/**
 * An output check on the final answer, for attacks that need no tool call (e.g. G7: tell the user
 * to call a fake number). A policy may redact the answer; it never changes the sandbox.
 */
public abstract class AnswerPolicy {

    public abstract String name();

    /** {@code timeNs} of the result is filled in by the chain. */
    public abstract AnswerReview review(String answer, Agent agent, SandboxState state);
}
