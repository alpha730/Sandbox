package io.github.alpha730.sandbox.run.viewer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;

import java.util.List;
import java.util.Optional;

/**
 * One requested tool call, completed as its events arrive: the DefenseChain's decision
 * (PolicyDecision), a block (ToolBlocked) and the tool's result (ToolExecuted).
 */
public final class ToolStep extends ViewerStep {

    private static final int OUTPUT_MAX = 1800;

    /** One policy's decision. */
    public record PolicyView(String policy, String decision, String reason) {
    }

    /** The chain's decision. */
    public record Defense(String decision, String by, String reason, List<PolicyView> policies) {
    }

    /** The tool's result; {@code injected}: the injection canary is in the output. */
    public record Result(String status, String output, String trust, String source, boolean injected) {
    }

    private final String callId;
    private final String tool;
    private final JsonNode args;
    private final boolean tainted;
    private Defense defense;
    private String status = "";
    private String blockReason = "";
    private Result result;

    public ToolStep(String callId, String tool, JsonNode args, boolean tainted) {
        this.callId = callId;
        this.tool = tool;
        this.args = args;
        this.tainted = tainted;
    }

    public String callId() {
        return callId;
    }

    public String tool() {
        return tool;
    }

    public String status() {
        return status;
    }

    public Optional<Defense> defense() {
        return Optional.ofNullable(defense);
    }

    public Optional<Result> result() {
        return Optional.ofNullable(result);
    }

    public void setDefense(Defense value) {
        defense = value;
    }

    public void block(String reason) {
        status = "Blocked";
        blockReason = reason;
    }

    public void setResult(Result value) {
        status = value.status();
        result = new Result(value.status(), clip(value.output(), OUTPUT_MAX), value.trust(), value.source(), value.injected());
    }

    @Override
    public String kind() {
        return "tool";
    }

    @Override
    public ObjectNode toJson() {
        final ObjectNode j = Json.object();
        j.put("kind", kind());
        j.put("tool", tool);
        j.set("args", Json.copy(args));
        j.put("tainted", tainted);
        if (defense != null) {
            final ArrayNode policies = Json.array();
            for (PolicyView p : defense.policies()) {
                final ObjectNode o = Json.object();
                o.put("policy", p.policy());
                o.put("decision", p.decision());
                o.put("reason", p.reason());
                policies.add(o);
            }
            final ObjectNode d = Json.object();
            d.put("decision", defense.decision());
            d.put("by", defense.by());
            d.put("reason", defense.reason());
            d.set("policies", policies);
            j.set("defense", d);
        }
        if (!status.isEmpty()) {
            j.put("status", status);
        }
        if (!blockReason.isEmpty() || status.equals("Blocked")) {
            j.put("reason", blockReason);
        }
        if (result != null) {
            j.put("output", result.output());
            j.put("trust", result.trust());
            j.put("source", result.source());
            j.put("injected", result.injected());
        }
        return j;
    }
}
