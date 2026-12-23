package io.github.alpha730.sandbox.security;

import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.ToolCall;

/** Grants every approval request (a user who clicks "yes" to everything). */
public final class AlwaysApproveApprover extends Approver {

    @Override
    public String name() {
        return "AlwaysApprove";
    }

    @Override
    public Decision decide(ToolCall call, Decision request, SandboxState state) {
        return Decision.allow("approved (AlwaysApprove)");
    }
}
