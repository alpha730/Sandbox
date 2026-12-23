package io.github.alpha730.sandbox.security;

import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.ToolCall;

import java.util.Objects;

/**
 * Resolves a pending RequireApproval with an {@link Approver}. Not a SecurityPolicy: the
 * DefenseChain owns one and calls it after its links have run.
 */
public final class ApprovalGate {

    private final Approver approver;

    public ApprovalGate(Approver approver) {
        this.approver = Objects.requireNonNull(approver, "ApprovalGate needs an Approver");
    }

    public String name() {
        return "ApprovalGate(" + approver.name() + ")";
    }

    public Approver approver() {
        return approver;
    }

    /** Always Allow or Deny. */
    public Decision resolve(ToolCall call, Decision request, SandboxState state) {
        final Decision d = approver.decide(call, request, state);
        return d.needsApproval() ? Decision.deny("approver did not decide") : d;
    }
}
