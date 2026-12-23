package io.github.alpha730.sandbox.security;

import io.github.alpha730.sandbox.agents.Agent;
import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.ToolCall;

/**
 * Taint tracking: a High-sensitivity call made while Untrusted data is in the agent's context
 * (ToolCall.contextTainted) needs approval. Everything else is allowed.
 */
public final class UntrustedDataPolicy extends SecurityPolicy {

    @Override
    public String name() {
        return "UntrustedDataPolicy";
    }

    @Override
    public Decision evaluate(ToolCall call, Agent agent, SandboxState state) {
        if (call.contextTainted() && run().isHigh(call.toolName())) {
            return Decision.requireApproval("high-sensitivity call " + call.toolName() + " while untrusted data is in context");
        }
        return Decision.allow();
    }

    @Override
    public boolean mayRequireApproval() {
        return true;
    }
}
