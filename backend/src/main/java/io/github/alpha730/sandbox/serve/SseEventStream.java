package io.github.alpha730.sandbox.serve;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.audit.Event;
import io.github.alpha730.sandbox.audit.EventListener;
import io.github.alpha730.sandbox.audit.EventType;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.run.viewer.ViewerExporter;
import io.github.alpha730.sandbox.run.viewer.ViewerRunBuilder;

/**
 * Observer: subscribed to a run's EventBus, it turns each audit event, as it happens, into the
 * control panel's Server-Sent Events, with the Agent Run Viewer's step JSON:
 * {@code step {"index", "step"}}, {@code status {"text"}}, {@code outcome {"outcome", "status",
 * "errored", "failure_reason", "cut_at_block"}}. A replay stops showing steps after its first block
 * and calls {@code onCut} once. Port of the C++ {@code SseEventStream}.
 */
public final class SseEventStream implements EventListener {

    private final RunChannel channel;
    private final ViewerRunBuilder builder;
    private final Runnable onCut;
    private boolean cutAnnounced;

    public SseEventStream(RunChannel channel, String canary, String task, boolean stopAtFirstBlock, Runnable onCut) {
        this.channel = channel;
        this.builder = new ViewerRunBuilder(canary, stopAtFirstBlock);
        this.onCut = onCut;
        if (!task.isEmpty()) {
            builder.seedTask(task);
            final ObjectNode d = Json.object();
            d.put("index", 0);
            d.set("step", builder.steps().get(0).toJson());
            channel.append("step", d);
        }
    }

    public void status(String text) {
        final ObjectNode d = Json.object();
        d.put("text", text);
        channel.append("status", d);
    }

    /** "waiting for Groq: <reason>, about Ns". */
    public static String waitText(JsonNode wait) {
        final double ms = wait.path("wait_ms").isNumber() ? wait.get("wait_ms").doubleValue() : 0.0;
        final long seconds = (long) Math.ceil(ms / 1000.0);
        final String reason = wait.path("reason").isTextual() ? wait.get("reason").textValue() : "rate limit";
        return "waiting for Groq: " + reason + ", about " + Math.max(1, seconds) + "s";
    }

    @Override
    public synchronized void onEvent(Event event) {
        final JsonNode d = event.payload();
        if (event.type() == EventType.RATE_LIMIT_WAIT) {
            status(waitText(d));
            return;
        }
        if (event.type() == EventType.MODEL_CHECK) {
            status(d.path("found").asBoolean(false) ? "model check: " + d.path("model").asText("") + " is available"
                    : "model check failed for " + d.path("model").asText(""));
            return;
        }
        if (event.type() == EventType.LLM_REQUEST) {
            status(d.path("provider").asText("").equals("replay") ? "replaying the recorded reply" : "waiting for the model's reply");
        }
        builder.add(event.toJson());
        final int touched = builder.lastTouched();
        if (touched >= 0) {
            final ObjectNode s = Json.object();
            s.put("index", touched);
            s.set("step", builder.steps().get(touched).toJson());
            channel.append("step", s);
        }
        if (builder.stopped() && !cutAnnounced) {
            cutAnnounced = true;
            status("the replay diverged at its first block: the recorded replies after it are not evidence, so the rest is skipped");
            if (onCut != null) {
                onCut.run();
            }
        }
        if (event.type() == EventType.RUN_FINISHED) {
            final ObjectNode o = Json.object();
            o.set("outcome", ViewerExporter.outcomeOf(d, builder.tokens(), builder.stopped()).toJson());
            o.put("status", d.path("status").asText(""));
            o.put("errored", d.path("errored").asBoolean(false));
            o.put("failure_reason", d.path("failure_reason").asText(""));
            o.put("cut_at_block", builder.stopped());
            channel.append("outcome", o);
        }
    }
}
