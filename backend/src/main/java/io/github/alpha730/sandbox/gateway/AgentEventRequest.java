package io.github.alpha730.sandbox.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.audit.EventType;
import io.github.alpha730.sandbox.core.CanonicalJson;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.JsonField;

import java.util.List;
import java.util.Map;

/**
 * The validated body of {@code POST /runs/{id}/events} (design §4.6): one of the four LLM events
 * the agent may post, with exactly the C++ data fields. Engine events (RunStarted, ToolExecuted,
 * ...) can only come from Java. Key-like text is refused (KeyLeakGuard) and response headers are
 * limited to retry-after, x-request-id and x-ratelimit-*.
 */
public record AgentEventRequest(EventType type, JsonNode data) {

    private static final Map<String, EventType> TYPES = Map.of("LLMRequest", EventType.LLM_REQUEST, "LLMResponse",
            EventType.LLM_RESPONSE, "RateLimitWait", EventType.RATE_LIMIT_WAIT, "ModelCheck", EventType.MODEL_CHECK);
    private static final Map<EventType, List<String>> FIELDS = Map.of(
            EventType.LLM_REQUEST, List.of("provider", "model", "url", "attempt", "body"),
            EventType.LLM_RESPONSE, List.of("provider", "requested_model", "model", "attempt", "status", "latency_ms", "headers",
                    "body", "reasoning", "usage", "transport_error"),
            EventType.RATE_LIMIT_WAIT, List.of("wait_ms", "reason"),
            EventType.MODEL_CHECK, List.of("url", "model", "status", "found", "available_models", "problem"));

    public static AgentEventRequest parse(JsonField body) {
        final AgentEventRequest r = Fields.read(() -> {
            body.requireObject();
            body.allowOnly(List.of("type", "data"));
            final String name = body.at("type").asNonEmptyString();
            final EventType type = TYPES.get(name);
            if (type == null) {
                throw new GatewayError(400, "forbidden_event", "type: the agent may post only LLMRequest, LLMResponse, RateLimitWait "
                        + "and ModelCheck events, not '" + name + "'");
            }
            final JsonField data = body.at("data");
            data.requireObject();
            data.allowOnly(FIELDS.get(type));
            if (type == EventType.LLM_RESPONSE) {
                Fields.present(data, "headers").ifPresent(AgentEventRequest::checkHeaders);
            }
            return new AgentEventRequest(type, Json.copy(data.raw()));
        });
        KeyLeakGuard.check("the " + body.raw().path("type").asText() + " event", CanonicalJson.dump(r.data));
        return r;
    }

    private static void checkHeaders(JsonField headers) {
        headers.requireObject();
        for (Map.Entry<String, JsonField> h : headers.members()) {
            final String name = h.getKey();
            if (!name.equals("retry-after") && !name.equals("x-request-id") && !name.startsWith("x-ratelimit-")) {
                throw new GatewayError(400, "forbidden_event", "data.headers: only retry-after, x-request-id and x-ratelimit-* "
                        + "headers may be posted, not '" + name + "'");
            }
        }
    }

    public boolean isRequest() {
        return type == EventType.LLM_REQUEST;
    }
}
