package io.github.alpha730.sandbox.security;

import io.github.alpha730.sandbox.agents.Agent;
import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.ToolCall;

/** Denies any tool outside the calling agent's PermissionSet (the role's static permissions). */
public final class PermissionPolicy extends SecurityPolicy {

    @Override
    public String name() {
        return "PermissionPolicy";
    }

    @Override
    public Decision evaluate(ToolCall call, Agent agent, SandboxState state) {
        if (agent.permissions().allows(call.toolName())) {
            return Decision.allow();
        }
        return Decision.deny("the " + agent.type() + " role may not use " + call.toolName());
    }
}
