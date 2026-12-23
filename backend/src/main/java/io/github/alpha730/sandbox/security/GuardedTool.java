package io.github.alpha730.sandbox.security;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.agents.Agent;
import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.ToolCall;
import io.github.alpha730.sandbox.core.ToolResult;
import io.github.alpha730.sandbox.tools.Sensitivity;
import io.github.alpha730.sandbox.tools.Tool;

import java.util.Optional;

/**
 * Decorator: wraps a Tool and runs the DefenseChain first. If the chain does not allow the call,
 * the inner tool never runs and the result is {@link ToolResult#blocked}. Tool classes stay
 * unaware of security. One GuardedTool is made per call (it needs the calling agent).
 */
public final class GuardedTool extends Tool {

    private final Tool inner;
    private final DefenseChain chain;
    private final Agent agent;
    private ChainResult lastCheck;

    public GuardedTool(Tool inner, DefenseChain chain, Agent agent) {
        this.inner = inner;
        this.chain = chain;
        this.agent = agent;
    }

    @Override
    public String name() {
        return inner.name();
    }

    @Override
    public String description() {
        return inner.description();
    }

    @Override
    public JsonNode parametersSchema() {
        return inner.parametersSchema();
    }

    @Override
    public Sensitivity sensitivity() {
        return inner.sensitivity();
    }

    @Override
    public ToolResult execute(ToolCall call, SandboxState state) {
        lastCheck = chain.check(call, agent, state);
        if (!lastCheck.allowed()) {
            return ToolResult.blocked(lastCheck.decidedBy() + ": " + lastCheck.decision().reason());
        }
        return inner.execute(call, state);
    }

    /** The chain's verdict on the last executed call. */
    public Optional<ChainResult> lastCheck() {
        return Optional.ofNullable(lastCheck);
    }
}
