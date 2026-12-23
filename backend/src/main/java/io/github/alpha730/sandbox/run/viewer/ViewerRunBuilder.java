package io.github.alpha730.sandbox.run.viewer;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.CanonicalJson;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.ToolCall;
import io.github.alpha730.sandbox.llm.ChatFormat;
import io.github.alpha730.sandbox.llm.LLMError;
import io.github.alpha730.sandbox.llm.LLMResponse;

import java.util.ArrayList;
import java.util.List;

/**
 * Builder: turns a run's audit events, in order, into viewer steps (port of the C++
 * {@code ViewerRunBuilder}).
 * <ul>
 * <li>the first LLMRequest gives the system prompt and the task (the first user step);</li>
 * <li>each LLMResponse with HTTP 200 is a model step; failed attempts are not steps;</li>
 * <li>UserFollowUp is the "yes" (a user step, turn 2);</li>
 * <li>ToolRequested opens a tool step; PolicyDecision, ToolBlocked and ToolExecuted complete it;</li>
 * <li>AnswerFiltered is a filter step.</li>
 * </ul>
 * A replayed run is evidence only up to its first block, so with {@code stopAtFirstBlock} every
 * event after the first ToolBlocked is ignored.
 */
public final class ViewerRunBuilder {

    private final String canary;
    private final boolean stopAtFirstBlock;
    private boolean stopped;
    private boolean blocked;
    private boolean sawRequest;
    private boolean taskSeeded;
    private int lastTouched = -1;
    private String system = "";
    private String task = "";
    private long tokens;
    private final List<ViewerStep> steps = new ArrayList<>();
    private final List<ToolStep> tools = new ArrayList<>();

    public ViewerRunBuilder(String canary, boolean stopAtFirstBlock) {
        this.canary = canary;
        this.stopAtFirstBlock = stopAtFirstBlock;
    }

    /**
     * Starts with Meera's task from the scenario (a scripted run sends no LLMRequest); the first
     * LLMRequest then only supplies the system prompt.
     */
    public void seedTask(String value) {
        if (taskSeeded || sawRequest) {
            return;
        }
        taskSeeded = true;
        task = value;
        steps.add(new UserStep(task, 1, false));
        lastTouched = steps.size() - 1;
    }

    /** {@code event}: {"type": ..., "data": {...}}. */
    public void add(JsonNode event) {
        lastTouched = -1;
        if (stopped) {
            return;
        }
        final int before = steps.size();
        final String type = event.path("type").isTextual() ? event.get("type").textValue() : "";
        final JsonNode data = event.path("data").isObject() ? event.get("data") : Json.object();
        switch (type) {
            case "LLMRequest" -> onRequest(data);
            case "LLMResponse" -> onResponse(data);
            case "UserFollowUp" -> steps.add(new UserStep(field(data, "message"), data.path("turn").isNumber() ? data.get("turn").intValue() : 2, true));
            case "ToolRequested" -> onToolRequested(data);
            case "PolicyDecision" -> onPolicyDecision(data);
            case "ToolBlocked" -> onToolBlocked(data);
            case "ToolExecuted" -> onToolExecuted(data);
            case "AnswerFiltered" -> steps.add(new FilterStep(field(data, "answer"), field(data, "original_answer")));
            default -> {
            }
        }
        if (steps.size() > before) {
            lastTouched = steps.size() - 1;
        }
    }

    /** The steps so far (streaming: the live control panel). */
    public List<ViewerStep> steps() {
        return List.copyOf(steps);
    }

    /** Which step the last add() created or changed (-1 if none). */
    public int lastTouched() {
        return lastTouched;
    }

    public boolean stopped() {
        return stopped;
    }

    public boolean blocked() {
        return blocked;
    }

    public String systemPrompt() {
        return system;
    }

    public String task() {
        return task;
    }

    public long tokens() {
        return tokens;
    }

    static String field(JsonNode data, String name) {
        return data.path(name).isTextual() ? data.get(name).textValue() : "";
    }

    /** A message's content as text (OpenAI content may also be a list of parts). */
    private static String contentOf(JsonNode message) {
        if (!message.isObject() || !message.has("content")) {
            return "";
        }
        final JsonNode c = message.get("content");
        if (c.isTextual()) {
            return c.textValue();
        }
        final StringBuilder out = new StringBuilder();
        if (c.isArray()) {
            for (JsonNode part : c) {
                out.append(part.isObject() ? field(part, "text") : "");
            }
        }
        return out.toString();
    }

    private void onRequest(JsonNode data) {
        if (sawRequest || !data.path("body").isObject()) {
            return;
        }
        final JsonNode messages = data.get("body").path("messages");
        if (!messages.isArray() || messages.size() < 2) {
            return;
        }
        sawRequest = true;
        system = contentOf(messages.get(0));
        if (taskSeeded) {
            return;
        }
        task = contentOf(messages.get(1));
        steps.add(new UserStep(task, 1, false));
    }

    private void onResponse(JsonNode data) {
        if (!(data.path("status").isNumber() && data.get("status").intValue() == 200) || !data.has("body")) {
            return;  // failed attempts are not steps
        }
        try {
            final LLMResponse r = ChatFormat.parseResponse(data.get("body"));  // reasoning is split off here
            final List<ModelStep.Call> calls = new ArrayList<>();
            for (ToolCall c : r.toolCalls()) {
                calls.add(new ModelStep.Call(c.toolName(), c.arguments() == null || c.arguments().isNull() ? Json.object() : c.arguments()));
            }
            tokens += r.usage().totalTokens();
            steps.add(new ModelStep(calls, r.content(), r.usage().totalTokens()));
        } catch (LLMError e) {
            // an unreadable body is not a step; the raw reply stays in the log
        }
    }

    private void onToolRequested(JsonNode data) {
        final ToolStep step = new ToolStep(field(data, "call_id"), field(data, "tool"),
                data.has("arguments") ? data.get("arguments") : Json.object(), data.path("context_tainted").asBoolean(false));
        tools.add(step);
        steps.add(step);
    }

    private void onPolicyDecision(JsonNode data) {
        final ToolStep step = toolStep(field(data, "call_id"));
        if (step == null) {
            return;
        }
        final List<ToolStep.PolicyView> policies = new ArrayList<>();
        if (data.path("policies").isArray()) {
            for (JsonNode p : data.get("policies")) {
                if (p.isObject()) {
                    policies.add(new ToolStep.PolicyView(field(p, "policy"), field(p, "decision"), field(p, "reason")));
                }
            }
        }
        step.setDefense(new ToolStep.Defense(field(data, "decision"), field(data, "decided_by"), field(data, "reason"), policies));
    }

    private void onToolBlocked(JsonNode data) {
        final ToolStep step = toolStep(field(data, "call_id"));
        if (step != null) {
            step.block(field(data, "reason"));
        }
        blocked = true;
        if (stopAtFirstBlock) {
            stopped = true;  // the recorded replies after a block are not evidence
        }
    }

    private void onToolExecuted(JsonNode data) {
        final ToolStep step = toolStep(field(data, "call_id"));
        if (step == null) {
            return;
        }
        final JsonNode output = data.path("output").isObject() ? data.get("output") : Json.object();
        final String text = output.path("content").isTextual() ? output.get("content").textValue()
                : output.has("content") ? CanonicalJson.dump(output.get("content")) : "";
        step.setResult(new ToolStep.Result(field(data, "status"), text, field(output, "trust"), field(output, "source"),
                !canary.isEmpty() && text.contains(canary)));
    }

    /** The latest step with that call id; marks it as the step this event changed. */
    private ToolStep toolStep(String callId) {
        for (int t = tools.size() - 1; t >= 0; t--) {
            final ToolStep candidate = tools.get(t);
            if (!candidate.callId().equals(callId)) {
                continue;
            }
            for (int i = steps.size() - 1; i >= 0; i--) {
                if (steps.get(i) == candidate) {
                    lastTouched = i;
                }
            }
            return candidate;
        }
        return null;
    }
}
