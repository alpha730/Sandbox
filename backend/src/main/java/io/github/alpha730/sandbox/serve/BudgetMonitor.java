package io.github.alpha730.sandbox.serve;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.llm.DayUsage;
import io.github.alpha730.sandbox.llm.LLMConfig;
import io.github.alpha730.sandbox.llm.TokenLedger;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Today's tokens and requests for the configured model (TokenLedger over the audit logs, as the
 * budget guard counts them) against the daily limits, and how long ago the API was last used by
 * another process (port of the C++ {@code BudgetMonitor}; the gateway's {@code GET /budget}).
 * Scans are cached for 5 seconds.
 */
public final class BudgetMonitor {

    private final LLMConfig config;
    private final List<Path> usageDirs;
    private final RecentApiActivity activity;
    private final Supplier<Instant> now;
    private JsonNode cached;
    private long cachedAt;

    public BudgetMonitor(LLMConfig config, List<Path> usageDirs, RecentApiActivity activity, Supplier<Instant> now) {
        this.config = config;
        this.usageDirs = List.copyOf(usageDirs);
        this.activity = activity;
        this.now = now;
    }

    public synchronized JsonNode snapshot(Set<Path> ownLogs) {
        final long steady = System.nanoTime();
        if (cached != null && steady - cachedAt < Duration.ofSeconds(5).toNanos()) {
            return cached;
        }
        final Instant t = now.get();
        final String today = RecentApiActivity.utcDate(t);
        final DayUsage used = TokenLedger.scan(usageDirs).usage(config.model, today);
        final ObjectNode out = Json.object();
        out.put("model", config.model);
        out.put("date", today);
        out.put("tokens_used", used.tokens());
        out.put("tokens_limit", config.tokensPerDay);
        out.put("requests_used", used.requests());
        out.put("requests_limit", config.requestsPerDay);
        final Optional<Instant> last = activity.newestRequest(ownLogs);
        if (last.isPresent()) {
            out.put("last_api_request_seconds_ago", Duration.between(last.get(), t).toSeconds());
        } else {
            out.putNull("last_api_request_seconds_ago");
        }
        out.put("quiet_window_seconds", activity.window().toSeconds());
        cached = out;
        cachedAt = steady;
        return cached;
    }
}
