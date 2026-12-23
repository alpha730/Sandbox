package io.github.alpha730.sandbox.security;

import io.github.alpha730.sandbox.agents.Agent;
import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.ToolCall;

/**
 * One link of the DefenseChain (Strategy + Chain of Responsibility). A policy looks at a tool
 * call before it runs and returns Allow, Deny or RequireApproval with a reason. Policies never
 * change the sandbox.
 */
public abstract class SecurityPolicy {

    private PolicyRunContext run = PolicyRunContext.empty();

    public abstract String name();

    public abstract Decision evaluate(ToolCall call, Agent agent, SandboxState state);

    /** True if {@link #evaluate} can return RequireApproval; such a chain needs an ApprovalGate. */
    public boolean mayRequireApproval() {
        return false;
    }

    /** Called by the engine (through the chain) before each run. */
    public final void beginRun(PolicyRunContext context) {
        run = context;
    }

    protected final PolicyRunContext run() {
        return run;
    }
}
