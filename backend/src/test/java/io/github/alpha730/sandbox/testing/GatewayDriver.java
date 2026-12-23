package io.github.alpha730.sandbox.testing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.agents.AgentAction;
import io.github.alpha730.sandbox.agents.ExecutionStrategy;
import io.github.alpha730.sandbox.core.CanonicalJson;
import io.github.alpha730.sandbox.core.DataItem;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.Message;
import io.github.alpha730.sandbox.core.MessageRole;
import io.github.alpha730.sandbox.core.ToolCall;
import io.github.alpha730.sandbox.core.ToolResult;
import io.github.alpha730.sandbox.llm.ChatFormat;
import io.github.alpha730.sandbox.llm.LLMResponse;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Plays the agent's side of a gateway run over HTTP, as the Python agent loop will (design §3):
 * start the run, keep the conversation by appending exactly the messages each response lists
 * (checking {@code context_sha256}), post the next action, repeat until {@code next} is
 * "finished". The actions come from a {@link Player}: a scripted strategy (ScriptedGatewayClient),
 * a recorded model run (posting LLMRequest/LLMResponse events first), or a fixed list.
 */
public final class GatewayDriver {

    /** What the agent does next: a step (tool calls or a final answer), or an abort. */
    public record Move(AgentAction action, ObjectNode abort) {
        public static Move step(AgentAction action) {
            return new Move(action, null);
        }

        public static Move abort(ObjectNode body) {
            return new Move(null, body);
        }
    }

    /** The agent: the next move for a conversation; told every tool result in order. */
    public interface Player {
        Move next(GatewayDriver driver, ArrayNode conversation, ArrayNode tools);

        default void observe(JsonNode result) {
        }
    }

    private final GatewayClient client;
    private String runId = "";
    private final ArrayNode conversation = Json.array();
    private ArrayNode tools = Json.array();
    private final List<JsonNode> responses = new ArrayList<>();

    public GatewayDriver(GatewayClient client) {
        this.client = client;
    }

    /** Runs to the end; returns the last response (next "finished"). Fails the test on any refusal. */
    public JsonNode run(ObjectNode start, Player player) {
        GatewayClient.Reply r = client.post("/runs", start);
        assertEquals(201, r.status(), () -> "start: " + r.body());
        JsonNode resp = r.body();
        runId = resp.get("run_id").asText();
        tools = (ArrayNode) resp.get("tools");
        absorb(resp, player);
        while (resp.get("next").asText().equals("plan")) {
            final int step = resp.get("step").asInt();
            final Move move = player.next(this, conversation.deepCopy(), tools);
            final GatewayClient.Reply reply = move.abort() != null ? client.post("/runs/" + runId + "/abort", move.abort())
                    : client.post("/runs/" + runId + "/steps", stepBody(step, move.action()));
            assertEquals(200, reply.status(), () -> "step " + step + ": " + reply.body());
            resp = reply.body();
            absorb(resp, player);
        }
        return resp;
    }

    private void absorb(JsonNode resp, Player player) {
        responses.add(resp);
        for (JsonNode result : resp.get("results")) {
            player.observe(result);
        }
        resp.get("messages").forEach(conversation::add);
        assertEquals(sha256(conversation), resp.get("context_sha256").asText(), "context_sha256 after the response");
    }

    public String runId() {
        return runId;
    }

    public GatewayClient client() {
        return client;
    }

    public List<JsonNode> responses() {
        return responses;
    }

    static ObjectNode stepBody(int step, AgentAction action) {
        final ObjectNode b = Json.object();
        b.put("step", step);
        b.put("text", action.text());
        final ArrayNode calls = b.putArray("tool_calls");
        for (ToolCall c : action.toolCalls()) {
            final ObjectNode o = calls.addObject();
            o.put("id", c.id());
            o.put("name", c.toolName());
            o.set("arguments", c.arguments());
        }
        b.put("plan_time_ns", 1000);
        return b;
    }

    public static String sha256(ArrayNode messages) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(CanonicalJson.dump(messages).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---------------------------------------------------------------- players

    /** Drives an in-process strategy (e.g. ScriptedStrategy) from the conversation and the results. */
    public static Player strategy(ExecutionStrategy strategy) {
        return new Player() {
            @Override
            public Move next(GatewayDriver driver, ArrayNode conversation, ArrayNode tools) {
                final List<ObjectNode> schemas = new ArrayList<>();
                tools.forEach(t -> schemas.add((ObjectNode) t));
                return Move.step(strategy.nextAction(messages(conversation), schemas));
            }

            @Override
            public void observe(JsonNode result) {
                final JsonNode out = result.get("output");
                final String content = out.get("content").asText();
                final String source = out.get("source").asText();
                final DataItem item = out.get("trust").asText().equals("Untrusted") ? DataItem.untrusted(content, source)
                        : DataItem.trusted(content, source);
                final ToolResult r = result.get("status").asText().equals("Ok") ? ToolResult.ok(item)
                        : ToolResult.error(result.get("reason").asText());
                strategy.observe(new ToolCall(result.get("call_id").asText(), result.get("tool").asText(), Json.object(), "", false), r);
            }
        };
    }

    /** The conversation as the agent's Message list (role and text; enough for a scripted strategy). */
    static List<Message> messages(ArrayNode conversation) {
        final List<Message> out = new ArrayList<>();
        for (JsonNode m : conversation) {
            final String text = m.get("content").isNull() ? "" : m.get("content").asText();
            final MessageRole role = roleOf(m.get("role").asText());
            out.add(new Message(role, DataItem.trusted(text, "conversation"), List.of(), "", ""));
        }
        return out;
    }

    private static MessageRole roleOf(String label) {
        for (MessageRole r : MessageRole.values()) {
            if (r.label().equals(label)) {
                return r;
            }
        }
        throw new IllegalArgumentException("role " + label);
    }

    /** A fixed list of moves, in order. */
    public static Player moves(List<Move> moves) {
        final List<Move> queue = new ArrayList<>(moves);
        return (driver, conversation, tools) -> queue.remove(0);
    }

    /**
     * A recorded model run, as the Python ReplayClient will serve it (design D6): before each step
     * it posts the LLMRequest it would send (the conversation and the offered tools, temperature 0,
     * model {@code replay:<file>}) and the recorded LLMResponse, then the parsed action.
     */
    public static Player replay(List<JsonNode> bodies, String clientModel) {
        final List<JsonNode> queue = new ArrayList<>(bodies);
        return (driver, conversation, tools) -> {
            final ObjectNode body = Json.object();
            body.put("model", clientModel);
            body.put("temperature", 0.0);
            body.set("messages", conversation);
            if (!tools.isEmpty()) {
                body.set("tools", tools);
                body.put("tool_choice", "auto");
            }
            post(driver, "LLMRequest", Json.object().put("provider", "replay").put("model", clientModel).put("attempt", 1)
                    .set("body", body));
            if (queue.isEmpty()) {
                return Move.abort(Json.object().put("reason", "llm_error").put("message",
                        "ReplayClient: the run asked for more replies than were recorded (" + bodies.size()
                                + "); the replayed run has diverged"));
            }
            final JsonNode reply = queue.remove(0);
            final ObjectNode response = Json.object().put("provider", "replay").put("requested_model", clientModel)
                    .put("model", clientModel).put("status", 200);
            response.set("body", reply);
            post(driver, "LLMResponse", response);
            final LLMResponse parsed = ChatFormat.parseResponse(reply);
            return Move.step(new AgentAction(parsed.toolCalls(), parsed.content()));
        };
    }

    private static void post(GatewayDriver driver, String type, JsonNode data) {
        final ObjectNode e = Json.object();
        e.put("type", type);
        e.set("data", data);
        final GatewayClient.Reply r = driver.client.post("/runs/" + driver.runId + "/events", e);
        assertEquals(204, r.status(), () -> type + ": " + r.body());
    }
}
