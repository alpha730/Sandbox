package io.github.alpha730.sandbox.web;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.TimeUtil;
import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.llm.LLMConfig;
import io.github.alpha730.sandbox.run.ExperimentPlan;
import io.github.alpha730.sandbox.serve.ServerRateLimits;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * The body of {@code GET /api/rate-limits} (docs/frontend-design.md §4): Groq's request count from
 * the newest logged reply of the panel's model (the gateway's {@code /rate-limits} source), what has
 * refilled since ({@link RequestCount}), and, for a scenario, what one run of it may need: its
 * planning calls by the ExperimentPlan rule plus the config's format retries (the Python driver's
 * worst case). Display only: the worker's own count guards the runs.
 */
public final class RateLimitStatus {

    private RateLimitStatus() {
    }

    /**
     * @param config   the panel's LLM config (empty: started with --no-live)
     * @param scenario the scenario to size a run for, if any
     */
    public static ObjectNode of(Optional<LLMConfig> config, List<Path> usageDirs, Instant now, Optional<Scenario> scenario, boolean confirmOnce) {
        final ObjectNode out = Json.object();
        if (config.isEmpty()) {
            out.put("model", "");
            out.put("found", false);
            return out;
        }
        final LLMConfig llm = config.get();
        out.put("model", llm.model);
        out.put("estimate", true);
        if (scenario.isPresent()) {
            final ExperimentPlan plan = new ExperimentPlan(List.of(scenario.get()), List.of(), List.of(), 1, confirmOnce, Optional.empty(), Path.of(""));
            out.put("needed", plan.maxPlanningCalls(scenario.get().id()) + llm.formatRetries);
        }
        final Optional<ServerRateLimits.Seen> seen = ServerRateLimits.newest(usageDirs, llm.model, now);
        final Optional<RequestCount> count = seen.flatMap(s -> RequestCount.fromHeaders(s.headers()));
        if (seen.isEmpty() || count.isEmpty()) {
            out.put("found", false);
            return out;
        }
        final RequestCount c = count.get();
        final long ageMs = Math.max(0, Duration.between(seen.get().time(), now).toMillis());
        out.put("found", true);
        out.put("seen", TimeUtil.toIso8601Utc(seen.get().time()));
        out.put("age_s", ageMs / 1000);
        out.put("limit", c.limit());
        out.put("remaining", c.remaining());
        out.put("reset_ms", c.resetMs());
        if (c.intervalMs().isPresent()) {
            out.put("per_request_s", c.intervalMs().get() / 1000.0);
        } else {
            out.putNull("per_request_s");
        }
        out.put("available_now", c.available(ageMs));
        if (out.has("needed")) {
            final Optional<Long> wait = c.waitMs(ageMs, out.get("needed").asLong());
            if (wait.isPresent()) {
                out.put("wait_s", (wait.get() + 999) / 1000);
            } else {
                out.putNull("wait_s");  // more than the limit itself: such a run is refused
            }
        }
        return out;
    }
}
