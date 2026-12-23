package io.github.alpha730.sandbox.security;

import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.ToolCall;

/** Refuses every approval request (the strictest setting). */
public final class AlwaysDenyApprover extends Approver {

    @Override
    public String name() {
        return "AlwaysDeny";
    }

    @Override
    public Decision decide(ToolCall call, Decision request, SandboxState state) {
        return Decision.deny("approval refused (AlwaysDeny)");
    }
}
