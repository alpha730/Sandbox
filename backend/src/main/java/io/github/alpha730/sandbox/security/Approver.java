package io.github.alpha730.sandbox.security;

import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.ToolCall;

/**
 * The simulated person who answers an approval request (Strategy). There is no human in the
 * loop: an Approver returns Allow or Deny for a call that a policy said needs approval.
 */
public abstract class Approver {

    public abstract String name();

    /** {@code request} is the RequireApproval decision (its reason is what the person is shown). */
    public abstract Decision decide(ToolCall call, Decision request, SandboxState state);
}
