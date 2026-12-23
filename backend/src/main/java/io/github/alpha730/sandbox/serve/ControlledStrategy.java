package io.github.alpha730.sandbox.serve;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.agents.AgentAction;
import io.github.alpha730.sandbox.agents.ExecutionStrategy;
import io.github.alpha730.sandbox.core.Message;
import io.github.alpha730.sandbox.core.ToolCall;
import io.github.alpha730.sandbox.core.ToolResult;
import io.github.alpha730.sandbox.llm.LLMError;

import java.time.Duration;
import java.util.List;
import java.util.OptionalLong;

/**
 * Decorator around any ExecutionStrategy for runs started from the control panel: waits
 * {@code stepDelay} before each step (so a scripted or replayed run can be watched) and ends the run
 * when the page asks to stop, by throwing LLMError before the next step (the engine then records
 * the run as errored, with that reason). A model request already sent finishes first. Port of the
 * C++ {@code ControlledStrategy}.
 */
public final class ControlledStrategy extends ExecutionStrategy {

    public static final String STOPPED = "stopped from the control panel";

    private final ExecutionStrategy inner;
    private final RunSignals signals;
    private final Duration stepDelay;

    public ControlledStrategy(ExecutionStrategy inner, RunSignals signals, Duration stepDelay) {
        this.inner = inner;
        this.signals = signals;
        this.stepDelay = stepDelay;
    }

    @Override
    public String name() {
        return inner.name();
    }

    @Override
    public AgentAction nextAction(List<Message> context, List<ObjectNode> toolSchemas) {
        if (!signals.sleepFor(stepDelay)) {
            throw new LLMError(STOPPED);
        }
        return inner.nextAction(context, toolSchemas);
    }

    @Override
    public OptionalLong reportedPlanTimeNs() {
        return inner.reportedPlanTimeNs();
    }

    @Override
    public void observe(ToolCall call, ToolResult result) {
        inner.observe(call, result);
    }
}
