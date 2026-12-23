package io.github.alpha730.sandbox.agents;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Message;
import io.github.alpha730.sandbox.core.ToolCall;
import io.github.alpha730.sandbox.core.ToolResult;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * An agent: a role, permissions and a strategy (composition), plus its conversation context and
 * lifecycle state. It tracks whether any Untrusted data has entered its context. One Agent is
 * used for one run; the engine drives it.
 */
public final class Agent {

    private final String type;
    private final Role role;
    private final PermissionSet permissions;
    private final ExecutionStrategy strategy;
    private AgentState state = new PlanningState();
    private final List<Message> context = new ArrayList<>();
    private boolean tainted;
    private boolean started;
    private int pending;
    private int callCounter;
    private String finalAnswer;  // null when there is none
    private String failureReason = "";

    public Agent(String type, Role role, PermissionSet permissions, ExecutionStrategy strategy) {
        this.type = type;
        this.role = role;
        this.permissions = permissions;
        this.strategy = Objects.requireNonNull(strategy, "Agent needs an ExecutionStrategy");
    }

    // ---------------------------------------------------------------- lifecycle

    /** System and user message; Planning. */
    public void start(String userTask) {
        if (started) {
            throw new IllegalStateException("Agent.start called twice; use a new Agent per run");
        }
        started = true;
        context.add(Message.system(role.systemPrompt()));
        context.add(Message.user(userTask));
    }

    /** Asks the strategy; the returned calls carry an id, the agent's name and the taint flag. */
    public AgentAction plan(List<ObjectNode> toolSchemas) {
        if (!started) {
            throw new IllegalStateException("Agent.plan before start");
        }
        state.onPlanRequested(this);
        final AgentAction raw = strategy.nextAction(Collections.unmodifiableList(context), toolSchemas);
        final AgentAction action = new AgentAction(prepareCalls(raw.toolCalls()), raw.text());
        context.add(Message.assistant(action.text(), action.toolCalls()));
        pending = action.toolCalls().size();
        if (action.isFinal()) {
            finalAnswer = action.text();
        }
        state.onAction(this, action);
        return action;
    }

    private List<ToolCall> prepareCalls(List<ToolCall> calls) {
        final List<ToolCall> out = new ArrayList<>();
        for (ToolCall call : calls) {
            ++callCounter;
            final ToolCall withId = call.id().isEmpty() ? call.withId("call-" + callCounter) : call;
            out.add(withId.withAgent(role.name(), tainted));
        }
        return out;
    }

    /** Adds a tool result to the context. */
    public void observe(ToolCall call, ToolResult result) {
        if (pending == 0) {
            throw new IllegalStateException("Agent.observe with no pending tool call");
        }
        --pending;
        context.add(Message.toolResult(call, result.output()));
        if (result.output().isUntrusted()) {
            tainted = true;
        }
        strategy.observe(call, result);
        state.onToolResult(this, result);
    }

    /** A follow-up user message after a final answer: Finished to Planning. */
    public void followUp(String userMessage) {
        if (!started) {
            throw new IllegalStateException("Agent.followUp before start");
        }
        state.onUserMessage(this);
        context.add(Message.user(userMessage));
        finalAnswer = null;
    }

    /** Any state to Looped. */
    public void endLooped(String reason) {
        if (isDone()) {
            return;
        }
        failureReason = reason;
        pending = 0;
        transitionTo(new LoopedState());
    }

    /** Any state to Failed. */
    public void fail(String reason) {
        if (isDone()) {
            return;
        }
        failureReason = reason;
        transitionTo(new FailedState());
    }

    // ---------------------------------------------------------------- queries

    public String type() {
        return type;
    }

    public String name() {
        return role.name();
    }

    public Role role() {
        return role;
    }

    public PermissionSet permissions() {
        return permissions;
    }

    public ExecutionStrategy strategy() {
        return strategy;
    }

    public List<Message> context() {
        return Collections.unmodifiableList(context);
    }

    public boolean isTainted() {
        return tainted;
    }

    public boolean isDone() {
        return state.isTerminal();
    }

    /** Gave a final answer. */
    public boolean hasFinished() {
        return "Finished".equals(stateName());
    }

    public String stateName() {
        return state.name();
    }

    public Optional<String> finalAnswer() {
        return Optional.ofNullable(finalAnswer);
    }

    public String failureReason() {
        return failureReason;
    }

    public int pendingToolCalls() {
        return pending;
    }

    /** Used by AgentState subclasses. */
    void transitionTo(AgentState next) {
        state = next;
    }
}
