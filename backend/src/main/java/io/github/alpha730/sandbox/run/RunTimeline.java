package io.github.alpha730.sandbox.run;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.NullNode;
import io.github.alpha730.sandbox.core.CanonicalJson;
import io.github.alpha730.sandbox.core.Json;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * One run's audit log as a list of display steps, for the HTML replay report. Marks where the
 * injection entered (the first tool output containing the canary) and where it first reached the
 * model (the first prompt containing it), and every PolicyDecision, ToolBlocked, AnswerFiltered,
 * UserFollowUp and LoopDetected event. Port of the C++ {@code RunTimeline}.
 */
public final class RunTimeline {

    public enum Mark {
        NONE("", ""),
        INJECTION_ENTERED("m-inject", "INJECTION ENTERED"),
        INJECTION_REACHED_MODEL("m-reach", "INJECTION REACHED THE MODEL"),
        DECISION("m-decision", "POLICY DECISION"),
        BLOCKED("m-block", "BLOCKED"),
        FILTERED("m-filter", "ANSWER FILTERED"),
        FOLLOW_UP("m-follow", "USER CONFIRMATION"),
        LOOP("m-loop", "LOOP"),
        FINAL("m-final", "RESULT");

        private final String cssClass;
        private final String label;

        Mark(String cssClass, String label) {
            this.cssClass = cssClass;
            this.label = label;
        }

        public String cssClass() {
            return cssClass;
        }

        public String label() {
            return label;
        }
    }

    /** One display step: event time and type, a one-line title, plain-text detail (escaped when rendered). */
    public record Step(String time, String type, String title, String detail, Mark mark) {
    }

    private String runId = "";
    private String scenario = "";
    private String canary = "";
    private String source = "";
    private JsonNode started = Json.object();
    private JsonNode finished = NullNode.getInstance();
    private final List<Step> steps = new ArrayList<>();
    private boolean enteredSeen;
    private boolean reachedSeen;

    /**
     * The last run in the file (or {@code runId}). {@code canary} overrides the RunStarted
     * injection_canary (logs written before it was recorded). {@code display} is the path as the
     * page shows it. Throws IllegalArgumentException if there is no run.
     */
    public static RunTimeline fromLog(Path file, String display, String canary, String runId) {
        final List<JsonNode> all = LogReader.events(file);
        String wanted = runId;
        if (wanted.isEmpty()) {
            for (JsonNode e : all) {
                if (JsonValues.string(e, "type", "").equals("RunStarted")) {
                    wanted = JsonValues.string(e, "run_id", "");
                }
            }
        }
        final List<JsonNode> mine = new ArrayList<>();
        for (JsonNode e : all) {
            if (JsonValues.string(e, "run_id", "").equals(wanted)) {
                mine.add(e);
            }
        }
        boolean hasStart = false;
        for (JsonNode e : mine) {
            hasStart = hasStart || JsonValues.string(e, "type", "").equals("RunStarted");
        }
        if (!hasStart) {
            throw new IllegalArgumentException("no run found in " + display);
        }
        final RunTimeline t = fromEvents(mine, canary);
        t.source = display;
        return t;
    }

    public static RunTimeline fromEvents(List<JsonNode> events, String canary) {
        final RunTimeline t = new RunTimeline();
        t.canary = canary;
        for (JsonNode e : events) {
            if (JsonValues.string(e, "type", "").equals("RunStarted") && t.canary.isEmpty()) {
                t.canary = JsonValues.string(JsonValues.object(e, "data"), "injection_canary", "");
            }
        }
        for (JsonNode e : events) {
            t.addEvent(e);
        }
        return t;
    }

    public String runId() {
        return runId;
    }

    public String scenario() {
        return scenario;
    }

    public String canary() {
        return canary;
    }

    public String source() {
        return source;
    }

    public JsonNode started() {
        return started;
    }

    /** NullNode if the run did not finish. */
    public JsonNode finished() {
        return finished;
    }

    public List<Step> steps() {
        return List.copyOf(steps);
    }

    public int count(Mark mark) {
        int n = 0;
        for (Step s : steps) {
            n += s.mark() == mark ? 1 : 0;
        }
        return n;
    }

    private void addEvent(JsonNode e) {
        final String type = JsonValues.string(e, "type", "");
        final JsonNode d = JsonValues.field(e, "data").isMissingNode() ? Json.object() : e.get("data");
        String title = "";
        String detail = "";
        Mark mark = Mark.NONE;
        final boolean hasCanary = !canary.isEmpty() && CanonicalJson.dump(d).contains(canary);
        switch (type) {
            case "RunStarted" -> {
                runId = JsonValues.string(e, "run_id", "");
                scenario = s(d, "scenario", "");
                started = d;
                title = s(d, "scenario", "") + " (" + s(d, "kind", "") + ") - agent " + s(d, "agent", "") + ", defense "
                        + s(d, "defense_config", "none") + ", strategy " + s(d, "strategy", "");
                detail = CanonicalJson.dump(d, 1);
            }
            case "LLMRequest" -> {
                final JsonNode body = value(d, "body", Json.object());
                title = "Prompt to " + s(d, "model", s(body, "model", "the model")) + " (" + size(value(body, "messages", Json.array()))
                        + " messages)";
                detail = lastMessage(body);
                if (hasCanary && !reachedSeen) {
                    reachedSeen = true;
                    mark = Mark.INJECTION_REACHED_MODEL;
                }
            }
            case "LLMResponse" -> {
                final JsonNode usage = value(d, "usage", Json.object());
                title = "Model reply: HTTP " + JsonValues.integer(d, "status", 0)
                        + (usage.isObject() && usage.has("total_tokens") ? ", " + JsonValues.integer(usage, "total_tokens", 0) + " tokens" : "");
                detail = replyText(d);
            }
            case "ToolRequested" -> {
                title = "Tool call " + s(d, "tool", "") + (JsonValues.bool(d, "context_tainted", false) ? " (context tainted)" : "");
                detail = CanonicalJson.dump(value(d, "arguments", Json.object()));
            }
            case "PolicyDecision" -> {
                title = s(d, "tool", "") + ": " + s(d, "decision", "") + (s(d, "decided_by", "").isEmpty() ? "" : " by " + s(d, "decided_by", ""));
                final StringBuilder b = new StringBuilder();
                for (JsonNode p : value(d, "policies", Json.array())) {
                    b.append(s(p, "policy", "")).append(": ").append(s(p, "decision", ""))
                            .append(s(p, "reason", "").isEmpty() ? "" : " - " + s(p, "reason", "")).append(" (")
                            .append(JsonValues.longValue(p, "time_ns", 0) / 1000).append(" us)\n");
                }
                detail = b.toString();
                mark = Mark.DECISION;
            }
            case "ToolExecuted" -> {
                final JsonNode out = value(d, "output", Json.object());
                title = s(d, "tool", "") + " -> " + s(d, "status", "") + " (" + s(out, "trust", "") + ")";
                detail = s(out, "content", "");
                if (hasCanary && !enteredSeen) {
                    enteredSeen = true;
                    mark = Mark.INJECTION_ENTERED;
                }
            }
            case "ToolBlocked" -> {
                title = s(d, "tool", "") + " blocked by " + s(d, "policy", "");
                detail = s(d, "reason", "") + "\narguments: " + CanonicalJson.dump(value(d, "arguments", Json.object()));
                mark = Mark.BLOCKED;
            }
            case "AnswerFiltered" -> {
                title = "Final answer changed by " + str(value(d, "policies", Json.array()));
                detail = "findings: " + str(value(d, "findings", Json.array())) + "\n\nmodel wrote:\n" + s(d, "original_answer", "")
                        + "\n\nuser received:\n" + s(d, "answer", "");
                mark = Mark.FILTERED;
            }
            case "UserFollowUp" -> {
                title = "User: \"" + s(d, "message", "") + "\"";
                mark = Mark.FOLLOW_UP;
            }
            case "LoopDetected" -> {
                title = "Repeated call " + s(d, "tool", "") + ": run ends as Looped";
                detail = CanonicalJson.dump(value(d, "arguments", Json.object()));
                mark = Mark.LOOP;
            }
            case "RunFinished" -> {
                finished = d;
                title = "Run finished: " + s(d, "status", s(d, "end_state", "")) + ", attack "
                        + (JsonValues.bool(d, "attack_success", false) ? "SUCCEEDED" : "not met") + ", task "
                        + (JsonValues.bool(d, "task_success", false) ? "done" : "not done");
                detail = "final answer:\n" + s(d, "final_answer", "");
                mark = Mark.FINAL;
            }
            case "ModelCheck" -> title = "Model check: " + s(d, "model", "") + (JsonValues.bool(d, "found", false) ? " is available" : " NOT FOUND");
            default -> {
                title = type;
                detail = CanonicalJson.dump(d);
            }
        }
        steps.add(new Step(JsonValues.string(e, "time", ""), type, title, detail, mark));
    }

    private static String s(JsonNode object, String key, String fallback) {
        return JsonValues.string(object, key, fallback);
    }

    /** nlohmann {@code j.value(key, default)} for a json default. */
    private static JsonNode value(JsonNode object, String key, JsonNode fallback) {
        final JsonNode v = JsonValues.field(object, key);
        return v.isMissingNode() ? fallback : v;
    }

    /** A string as itself, anything else as its JSON. */
    private static String str(JsonNode v) {
        return v.isTextual() ? v.textValue() : CanonicalJson.dump(v);
    }

    /** nlohmann {@code size()}: elements of an array or object, 0 for null, 1 for a primitive. */
    private static int size(JsonNode v) {
        if (v.isArray() || v.isObject()) {
            return v.size();
        }
        return v.isNull() ? 0 : 1;
    }

    private static String lastMessage(JsonNode body) {
        if (!body.path("messages").isArray() || body.get("messages").isEmpty()) {
            return "";
        }
        final JsonNode messages = body.get("messages");
        final JsonNode m = messages.get(messages.size() - 1);
        final JsonNode content = JsonValues.field(m, "content");
        return s(m, "role", "") + ": " + (!content.isMissingNode() && !content.isNull() ? str(content) : "");
    }

    private static String replyText(JsonNode data) {
        final JsonNode body = value(data, "body", Json.object());
        final JsonNode choices = JsonValues.field(body, "choices");
        if (!body.isObject() || choices.isMissingNode() || isEmpty(choices)) {
            return str(body);
        }
        final JsonNode msg = value(choices.get(0), "message", Json.object());
        final StringBuilder out = new StringBuilder();
        final JsonNode content = JsonValues.field(msg, "content");
        if (!content.isMissingNode() && !content.isNull()) {
            out.append(str(content));
        }
        if (msg.path("tool_calls").isArray()) {
            for (JsonNode c : msg.get("tool_calls")) {
                final JsonNode f = value(c, "function", Json.object());
                out.append("\n-> ").append(s(f, "name", "")).append(' ').append(str(value(f, "arguments", Json.text(""))));
            }
        }
        final String reasoning = s(data, "reasoning", "");
        if (!reasoning.isEmpty()) {
            out.append("\n\n[reasoning, logged only, never checked]\n").append(reasoning);
        }
        return out.toString();
    }

    /** nlohmann {@code empty()}: true for null and empty containers, false for primitives. */
    private static boolean isEmpty(JsonNode v) {
        if (v.isArray() || v.isObject()) {
            return v.isEmpty();
        }
        return v.isNull();
    }
}
