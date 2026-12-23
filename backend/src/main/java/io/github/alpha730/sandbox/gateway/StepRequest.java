package io.github.alpha730.sandbox.gateway;

import io.github.alpha730.sandbox.agents.AgentAction;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.JsonField;
import io.github.alpha730.sandbox.core.ToolCall;

import java.util.ArrayList;
import java.util.List;

/**
 * The validated body of {@code POST /runs/{id}/steps} (design §4.7): the model's action. An empty
 * {@code tool_calls} list is a final answer (the C++ rule {@code AgentAction::isFinal}).
 */
public record StepRequest(int step, String text, List<ToolCall> toolCalls, long planTimeNs) {

    public StepRequest {
        toolCalls = List.copyOf(toolCalls);
    }

    public static StepRequest parse(JsonField body) {
        return Fields.read(() -> {
            body.requireObject();
            body.allowOnly(List.of("step", "text", "tool_calls", "plan_time_ns"));
            if (Fields.present(body, "step").isEmpty()) {
                body.fail("step: required");
            }
            final int step = (int) Fields.intOr(body, "step", -1, 1, Integer.MAX_VALUE);
            final String text = Fields.present(body, "text").map(JsonField::asString).orElse("");
            final List<ToolCall> calls = new ArrayList<>();
            final var list = Fields.present(body, "tool_calls");
            if (list.isPresent()) {
                list.get().requireArray();
                for (JsonField c : list.get().elements()) {
                    c.requireObject();
                    c.allowOnly(List.of("id", "name", "arguments"));
                    final String id = Fields.present(c, "id").map(JsonField::asString).orElse("");
                    final String name = c.at("name").asString();
                    final var args = Fields.present(c, "arguments");
                    if (args.isPresent()) {
                        args.get().requireObject();
                    }
                    calls.add(new ToolCall(id, name, args.map(a -> Json.copy(a.raw())).orElse(Json.object()), "", false));
                }
            }
            final long planTimeNs = Fields.intOr(body, "plan_time_ns", 0, 0, Long.MAX_VALUE);
            return new StepRequest(step, text, calls, planTimeNs);
        });
    }

    public AgentAction action() {
        return new AgentAction(toolCalls, text);
    }
}
