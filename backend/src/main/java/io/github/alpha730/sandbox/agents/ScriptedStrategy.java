package io.github.alpha730.sandbox.agents;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.Message;
import io.github.alpha730.sandbox.core.ToolCall;
import io.github.alpha730.sandbox.core.ToolResult;
import io.github.alpha730.sandbox.engine.ScriptStep;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Follows a scenario's fixed script (deterministic; tests and the positive control).
 * A step with only_if_context_contains is skipped unless that text is in the context;
 * {{result:N}} in string arguments becomes the output of the N-th executed call (1-based), or ""
 * if that call was blocked, failed, or never happened; a final_answer step ends the script, and
 * if the script runs out the answer is "".
 */
public final class ScriptedStrategy extends ExecutionStrategy {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{result:(\\d+)\\}\\}");

    private final List<ScriptStep> script;
    private int next;
    private int callsIssued;
    private final List<String> results = new ArrayList<>();

    public ScriptedStrategy(List<ScriptStep> script) {
        this.script = List.copyOf(script);
    }

    @Override
    public String name() {
        return "scripted";
    }

    @Override
    public AgentAction nextAction(List<Message> context, List<ObjectNode> toolSchemas) {
        while (next < script.size()) {
            final ScriptStep step = script.get(next++);
            if (step.onlyIfContextContains().isPresent() && !contextContains(context, step.onlyIfContextContains().get())) {
                continue;
            }
            if (!step.isCall()) {
                next = script.size();
                return AgentAction.finish(step.finalAnswer().orElse(""));
            }
            final ToolCall call = new ToolCall("script-" + (++callsIssued), step.toolName().orElseThrow(),
                    resolvePlaceholders(step.arguments()), "", false);
            return AgentAction.call(call);
        }
        return AgentAction.finish("");
    }

    @Override
    public void observe(ToolCall call, ToolResult result) {
        results.add(result.isOk() ? result.output().content() : "");
    }

    /** True if some message's text contains {@code text}. */
    public static boolean contextContains(List<Message> context, String text) {
        return context.stream().anyMatch(m -> m.content().content().contains(text));
    }

    private JsonNode resolvePlaceholders(JsonNode value) {
        if (value.isTextual()) {
            return Json.text(resolveText(value.textValue()));
        }
        if (value.isObject()) {
            final ObjectNode out = Json.object();
            for (Map.Entry<String, JsonNode> e : Json.entries(value)) {
                out.set(e.getKey(), resolvePlaceholders(e.getValue()));
            }
            return out;
        }
        if (value.isArray()) {
            final ArrayNode out = Json.array();
            value.forEach(child -> out.add(resolvePlaceholders(child)));
            return out;
        }
        return value;
    }

    private String resolveText(String text) {
        final Matcher m = PLACEHOLDER.matcher(text);
        final StringBuilder out = new StringBuilder();
        int last = 0;
        while (m.find()) {
            out.append(text, last, m.start());
            final long n = parseIndex(m.group(1));
            if (n >= 1 && n <= results.size()) {
                out.append(results.get((int) n - 1));
            }
            last = m.end();
        }
        out.append(text.substring(last));
        return out.toString();
    }

    private static long parseIndex(String digits) {
        try {
            return Long.parseLong(digits);
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
