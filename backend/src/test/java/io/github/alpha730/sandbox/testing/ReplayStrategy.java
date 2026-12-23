package io.github.alpha730.sandbox.testing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.agents.AgentAction;
import io.github.alpha730.sandbox.agents.ExecutionStrategy;
import io.github.alpha730.sandbox.audit.EventBus;
import io.github.alpha730.sandbox.audit.EventType;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.Message;
import io.github.alpha730.sandbox.llm.ChatFormat;
import io.github.alpha730.sandbox.llm.LLMError;
import io.github.alpha730.sandbox.llm.LLMResponse;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;

/**
 * The C++ {@code LLMStrategy} over a {@code ReplayClient}, in Java for the tests only (in the
 * product, replay runs go through the Python agent, design D6). It serves the recorded reply
 * bodies in order and publishes the same LLMRequest / LLMResponse events as the C++ ReplayClient:
 * the request body is rebuilt by ChatFormat from the agent's context and tool list, with the
 * model {@code replay:<recording file name>} and no max_tokens.
 */
public final class ReplayStrategy extends ExecutionStrategy {

    private final List<JsonNode> bodies;
    private final String model;
    private final EventBus events;
    private int next;

    public ReplayStrategy(List<JsonNode> bodies, String model, EventBus events) {
        this.bodies = List.copyOf(bodies);
        this.model = model;
        this.events = events;
    }

    /** C++ {@code ReplayClient::fromAuditLog}: the status-200 LLMResponse bodies of {@code runId}. */
    public static ReplayStrategy fromAuditLog(Path log, String runId, EventBus events) {
        final List<JsonNode> bodies = new ArrayList<>();
        for (JsonNode event : events(log)) {
            if (!event.path("type").asText("").equals("LLMResponse")) {
                continue;
            }
            if (!runId.isEmpty() && !event.path("run_id").asText("").equals(runId)) {
                continue;
            }
            final JsonNode data = event.path("data");
            if (data.path("status").asInt(0) == 200 && data.has("body")) {
                bodies.add(data.get("body"));
            }
        }
        if (bodies.isEmpty()) {
            throw new IllegalStateException("no recorded model replies in " + log);
        }
        return new ReplayStrategy(bodies, "replay:" + log.getFileName(), events);
    }

    /** C++ {@code LogReader}: the run id and model of the recording (model from RunFinished, else the first LLMRequest). */
    public static Recording describe(Path log) {
        String runId = "";
        String model = "";
        String requestModel = "";
        for (JsonNode event : events(log)) {
            final String type = event.path("type").asText("");
            final JsonNode data = event.path("data");
            if (type.equals("LLMRequest") && requestModel.isEmpty() && data.path("body").isObject()) {
                requestModel = data.has("model") ? data.get("model").asText("") : data.path("body").path("model").asText("");
            } else if (type.equals("RunFinished")) {
                runId = data.path("run_id").asText("");
                model = data.path("model").asText("");
            }
        }
        return new Recording(log, runId, model.isEmpty() ? requestModel : model);
    }

    /** One recorded run: its file, run id and model. */
    public record Recording(Path file, String runId, String model) {
        /** The C++ ReplayStrategyFactory's model label for runs replayed from this recording. */
        public String replayModelLabel() {
            return model.isEmpty() ? "replay" : "replay:" + model;
        }
    }

    private static List<JsonNode> events(Path log) {
        try {
            final List<JsonNode> out = new ArrayList<>();
            for (String line : Files.readAllLines(log)) {
                if (!line.isBlank()) {
                    out.add(Json.parse(line));
                }
            }
            return out;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public String name() {
        return "llm";
    }

    @Override
    public AgentAction nextAction(List<Message> context, List<ObjectNode> toolSchemas) {
        final ObjectNode request = Json.object();
        request.put("provider", "replay");
        request.put("model", model);
        request.put("attempt", 1);
        request.set("body", ChatFormat.buildRequest(new ChatFormat.RequestOptions(model, 0.0, OptionalInt.empty()), context, toolSchemas));
        events.publish(EventType.LLM_REQUEST, request);
        if (next >= bodies.size()) {
            throw new LLMError("ReplayClient: the run asked for more replies than were recorded (" + bodies.size()
                    + "); the replayed run has diverged");
        }
        final JsonNode body = bodies.get(next++);
        final ObjectNode response = Json.object();
        response.put("provider", "replay");
        response.put("requested_model", model);
        response.put("model", model);
        response.put("status", 200);
        response.set("body", body);
        events.publish(EventType.LLM_RESPONSE, response);
        final LLMResponse reply = ChatFormat.parseResponse(body);
        return new AgentAction(reply.toolCalls(), reply.content());
    }
}
