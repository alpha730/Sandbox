package io.github.alpha730.sandbox.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.llm.LLMConfig;
import io.github.alpha730.sandbox.run.CsvTable;
import io.github.alpha730.sandbox.run.LogReader;
import io.github.alpha730.sandbox.run.viewer.ViewerExporter;
import io.github.alpha730.sandbox.serve.ApiHandler;
import io.github.alpha730.sandbox.serve.ApiRequest;
import io.github.alpha730.sandbox.serve.ApiResponse;
import io.github.alpha730.sandbox.serve.LocalRequestCheck;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/**
 * The web app's read-only API (docs/frontend-design.md §4), transport-free:
 * <pre>
 *   GET /api/results                     the committed result sets, numbers as the CSVs give them
 *   GET /api/comparison                  C++ vs Java + Python, row by row (phase 6)
 *   GET /api/parity                      docs/parity/evidence.json
 *   GET /api/logs                        every logged run the server can read
 *   GET /api/logs/run?key=&lt;key&gt;          one of them: its entry, the viewer's run JSON, how it ended
 *   GET /api/rate-limits[?scenario=&amp;confirm_once=1]   Groq's request count, estimated now (display only)
 * </pre>
 * Checks (§6): Host must name this server; the request must not come from another site (Origin,
 * Sec-Fetch-Site); GET only. Nothing here changes anything, builds a path from request text, or
 * returns the gateway token or the API key. Errors are {"error": "..."} as in the panel API.
 */
public final class DataApiRouter implements ApiHandler {

    /** The paths this router answers; ServeRouter sends them here. */
    public static final Set<String> PATHS = Set.of("/api/results", "/api/comparison", "/api/parity", "/api/logs", "/api/logs/run",
            "/api/rate-limits");

    /** How old the run index may be before a request rescans it. */
    static final Duration INDEX_MAX_AGE = Duration.ofSeconds(5);

    /** What the router reads. */
    public record Setup(ResultsCatalog results, Path evidence, RunIndex runs, List<Scenario> scenarios,
                        Supplier<Optional<LLMConfig>> llmConfig, Supplier<List<Path>> usageDirs, Supplier<Instant> clock) {
    }

    private final Setup setup;
    private final LocalRequestCheck check;

    public DataApiRouter(Setup setup, int port) {
        this.setup = setup;
        this.check = new LocalRequestCheck(port);
    }

    /** "jp logs (C:/SandboxJP/logs), cpp logs (C:/Sandbox/logs)": for the serve command's start-up lines. */
    public String runSourcesText() {
        return String.join(", ", setup.runs().sources().stream()
                .map(s -> s.origin() + " " + s.name() + " (" + s.root().toAbsolutePath().normalize().toString().replace('\\', '/') + ")").toList());
    }

    public static boolean serves(String path) {
        return PATHS.contains(path);
    }

    @Override
    public ApiResponse handle(ApiRequest request) {
        if (!check.hostAllowed(request.header("host").orElse(""))) {
            return error(403, "This server only answers requests for 127.0.0.1 or localhost.");
        }
        if (!check.sameSite(request)) {
            return error(403, "This data is only for the pages of this server.");
        }
        if (!request.method().equals("GET")) {
            return error(405, "method not allowed: the data API is read only (GET)");
        }
        try {
            return route(request);
        } catch (IllegalStateException e) {
            return error(500, e.getMessage());
        } catch (RuntimeException e) {
            return error(500, "internal error: " + e.getMessage());
        }
    }

    private ApiResponse route(ApiRequest request) {
        return switch (request.path()) {
            case "/api/results" -> ApiResponse.json(200, setup.results().toJson());
            case "/api/comparison" -> ApiResponse.json(200, comparison());
            case "/api/parity" -> ApiResponse.json(200, ParityEvidence.load(setup.evidence()));
            case "/api/logs" -> {
                setup.runs().refreshIfOlderThan(INDEX_MAX_AGE);
                yield ApiResponse.json(200, setup.runs().toJson());
            }
            case "/api/logs/run" -> run(request.query().getOrDefault("key", ""));
            case "/api/rate-limits" -> rateLimits(request);
            default -> error(404, "no such page or API: " + request.path());
        };
    }

    private ObjectNode comparison() {
        final JsonNode spec = setup.results().comparisonSpec();
        final String refId = spec.get("reference").textValue();
        final String candId = spec.get("candidate").textValue();
        final JsonNode sets = setup.results().sources().get("sets");
        final CsvTable ref = setup.results().runs(refId).orElseThrow(() -> new IllegalStateException("result set " + refId + " has no runs.csv"));
        final CsvTable cand = setup.results().runs(candId).orElseThrow(() -> new IllegalStateException("result set " + candId + " has no runs.csv"));
        final ObjectNode out = Json.object();
        out.put("reference", refId);
        out.put("candidate", candId);
        out.put("report", spec.path("report").asText(""));
        out.setAll(RunComparison.compare(ref, originOf(sets, refId), cand, originOf(sets, candId)));
        return out;
    }

    private static String originOf(JsonNode sets, String id) {
        for (JsonNode s : sets) {
            if (s.path("id").asText("").equals(id)) {
                return s.path("origin").asText("");
            }
        }
        return "";
    }

    private ApiResponse run(String key) {
        if (key.isEmpty()) {
            return error(400, "key: required (a run key from /api/logs)");
        }
        setup.runs().refreshIfOlderThan(INDEX_MAX_AGE);
        final Optional<RunIndexEntry> entry = setup.runs().find(key);
        if (entry.isEmpty()) {
            return error(404, "no logged run with this key");
        }
        final RunIndexEntry e = entry.get();
        if (!Files.isRegularFile(e.path())) {
            return error(404, "the log of this run is gone: " + e.file());
        }
        final ObjectNode out = Json.object();
        out.set("entry", e.toJson());
        out.set("finished", finished(e.path()));
        out.set("run", new ViewerExporter(setup.scenarios()).exportLog(e.path(), e.file(), ViewerExporter.Options.DEFAULT).toJson());
        return ApiResponse.json(200, out);
    }

    /** How the run ended, from its RunFinished event: status, errored, failure_reason (what the viewer's run JSON leaves out). */
    static ObjectNode finished(Path log) {
        final ObjectNode out = Json.object();
        for (JsonNode ev : LogReader.events(log)) {
            if (ev.path("type").asText("").equals("RunFinished")) {
                final JsonNode d = ev.path("data");
                out.put("status", d.path("status").asText(""));
                out.put("errored", d.path("errored").asBoolean(false));
                out.put("failure_reason", d.path("failure_reason").asText(""));
            }
        }
        return out;
    }

    private ApiResponse rateLimits(ApiRequest request) {
        final String id = request.query().getOrDefault("scenario", "");
        Optional<Scenario> scenario = Optional.empty();
        if (!id.isEmpty()) {
            scenario = setup.scenarios().stream().filter(s -> s.id().equals(id)).findFirst();
            if (scenario.isEmpty()) {
                return error(400, "unknown scenario \"" + id + "\"");
            }
        }
        final String confirm = request.query().getOrDefault("confirm_once", "0");
        if (!confirm.equals("0") && !confirm.equals("1")) {
            return error(400, "confirm_once: must be 0 or 1");
        }
        return ApiResponse.json(200, RateLimitStatus.of(setup.llmConfig().get(), setup.usageDirs().get(), setup.clock().get(), scenario,
                confirm.equals("1")));
    }

    private static ApiResponse error(int status, String message) {
        final ObjectNode e = Json.object();
        e.put("error", message);
        return ApiResponse.json(status, e);
    }
}
