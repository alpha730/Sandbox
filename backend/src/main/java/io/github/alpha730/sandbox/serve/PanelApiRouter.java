package io.github.alpha730.sandbox.serve;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.llm.LLMConfig;
import io.github.alpha730.sandbox.run.viewer.ViewerDocument;
import io.github.alpha730.sandbox.run.viewer.ViewerExporter;
import io.github.alpha730.sandbox.run.viewer.ViewerPage;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * The control panel's HTTP API (C++ {@code ApiRouter}), transport-free, for the unchanged
 * frontend/live.html:
 * <pre>
 *   GET  /  and /live.html          the control panel page
 *   GET  /api/status                busy?, active run, live mode on/off (and why), model
 *   GET  /api/scenarios | /api/configs | /api/budget | /api/runs
 *   POST /api/runs                  {scenario, defense, agent, mode, confirmOnce, replaySpeed} -> {id}
 *   POST /api/runs/{id}/stop
 *   GET  /api/runs/{id}/events      Server-Sent Events (from Last-Event-ID + 1 on a reconnect)
 *   GET  /api/runs/{id}/viewer      the finished run as an Agent Run Viewer page
 * </pre>
 * Every request must name this server in Host (127.0.0.1 or localhost, against DNS rebinding); a
 * POST must also come from this page (Origin, if sent) with a JSON body, so another web site cannot
 * start runs. Errors are {"error": "..."}. The page never sees the session token or the API key.
 */
public final class PanelApiRouter implements ApiHandler {

    private final ServeCatalog catalog;
    private final PanelController runs;
    private final RunHistory history;
    private final int port;
    private final String livePage;
    private final Duration staleClaim;
    private BudgetMonitor budget;

    public PanelApiRouter(ServeCatalog catalog, PanelController runs, RunHistory history, int port, String livePage, Duration staleClaim) {
        this.catalog = catalog;
        this.runs = runs;
        this.history = history;
        this.port = port;
        this.livePage = livePage;
        this.staleClaim = staleClaim;
    }

    public static ApiResponse error(int status, String message) {
        final ObjectNode e = Json.object();
        e.put("error", message);
        return ApiResponse.json(status, e);
    }

    @Override
    public ApiResponse handle(ApiRequest request) {
        if (!hostAllowed(request.header("host").orElse(""))) {
            return error(403, "This server only answers requests for 127.0.0.1 or localhost.");
        }
        if (request.method().equals("POST")) {
            if (!originAllowed(request.header("origin").orElse(""))) {
                return error(403, "Requests must come from the control panel page itself.");
            }
            if (!request.header("content-type").orElse("").startsWith("application/json")) {
                return error(400, "POST bodies must be JSON (Content-Type: application/json).");
            }
        }
        try {
            return route(request);
        } catch (PanelError e) {
            return error(e.status(), e.getMessage());
        } catch (RuntimeException e) {
            return error(500, "internal error: " + e.getMessage());
        }
    }

    boolean hostAllowed(String host) {
        if (host.isEmpty()) {
            return true;  // HTTP/1.0 clients; the socket is bound to 127.0.0.1 anyway
        }
        final String p = ":" + port;
        return host.equals("127.0.0.1" + p) || host.equals("localhost" + p) || host.equals("127.0.0.1") || host.equals("localhost");
    }

    boolean originAllowed(String origin) {
        if (origin.isEmpty()) {
            return true;  // not a browser cross-site request (curl, same-origin GET)
        }
        final String p = ":" + port;
        return origin.equals("http://127.0.0.1" + p) || origin.equals("http://localhost" + p);
    }

    private ApiResponse route(ApiRequest request) {
        final String p = request.path();
        final boolean get = request.method().equals("GET");
        final boolean post = request.method().equals("POST");
        runs.expireStaleClaim(staleClaim);
        if (get && (p.equals("/") || p.equals("/live.html"))) {
            return ApiResponse.html(200, livePage);
        }
        if (get && p.equals("/api/status")) {
            return ApiResponse.json(200, status());
        }
        if (get && p.equals("/api/scenarios")) {
            return ApiResponse.json(200, catalog.scenariosJson());
        }
        if (get && p.equals("/api/configs")) {
            return ApiResponse.json(200, catalog.configsJson());
        }
        if (get && p.equals("/api/budget")) {
            return ApiResponse.json(200, budgetMonitor().map(m -> m.snapshot(history.logFiles())).orElse(Json.object()));
        }
        if (get && p.equals("/api/runs")) {
            return ApiResponse.json(200, history.toJson());
        }
        if (post && p.equals("/api/runs")) {
            final PanelRunRequest req = PanelRunRequest.fromJson(request.bodyText(), catalog);
            final String id = runs.start(req);
            final ObjectNode out = Json.object();
            out.put("id", id);
            out.set("request", req.toJson());
            return ApiResponse.json(201, out);
        }
        final String prefix = "/api/runs/";
        if (p.startsWith(prefix)) {
            final String rest = p.substring(prefix.length());
            final int slash = rest.indexOf('/');
            if (slash > 0) {
                return runRoute(request, rest.substring(0, slash), rest.substring(slash + 1));
            }
        }
        if (!get && !post) {
            return error(405, "method not allowed");
        }
        return error(404, "no such page or API: " + p);
    }

    private ApiResponse runRoute(ApiRequest request, String id, String action) {
        final Optional<RunHistory.Entry> entry = history.find(id);
        if (entry.isEmpty()) {
            return error(404, "no run " + id + " in this session");
        }
        if (request.method().equals("POST") && action.equals("stop")) {
            runs.stop(id);
            final ObjectNode out = Json.object();
            out.put("id", id);
            out.put("stopping", true);
            return ApiResponse.json(202, out);
        }
        if (request.method().equals("GET") && action.equals("events")) {
            int from = 0;
            final String last = request.header("last-event-id").orElse("");
            if (!last.isEmpty() && last.chars().allMatch(Character::isDigit) && last.length() < 10) {
                from = Integer.parseInt(last) + 1;
            }
            final RunChannel channel = entry.get().channel;
            final int start = from;
            return ApiResponse.streaming("text/event-stream", out -> stream(channel, start, out));
        }
        if (request.method().equals("GET") && action.equals("viewer")) {
            return viewerPage(entry.get());
        }
        return error(404, "no such run action: " + action);
    }

    /** The channel's frames from {@code from} on as they arrive; a comment every ~15 s keeps the connection open. */
    static void stream(RunChannel channel, int from, OutputStream out) throws IOException {
        int next = from;
        int idle = 0;
        while (true) {
            final boolean[] more = {true};
            final List<String> frames = channel.waitFrom(next, 1000, more);
            for (String f : frames) {
                out.write(f.getBytes(StandardCharsets.UTF_8));
            }
            next += frames.size();
            if (frames.isEmpty() && ++idle >= 15) {
                out.write(": keep-alive\n\n".getBytes(StandardCharsets.UTF_8));
                idle = 0;
            } else if (!frames.isEmpty()) {
                idle = 0;
            }
            out.flush();
            if (!more[0] && next >= channel.size()) {
                return;
            }
        }
    }

    private ObjectNode status() {
        final String off = runs.liveUnavailable();
        final boolean liveOn = off.isEmpty();
        final ObjectNode live = Json.object();
        live.put("available", liveOn);
        live.put("reason", off);
        live.put("model", runs.config().map(c -> c.model).orElse(""));
        final ObjectNode out = Json.object();
        out.put("busy", runs.busy());
        out.put("active_run", runs.activeId());
        out.set("live", live);
        out.put("worker", runs.workerConnected());
        final ArrayNode modes = Json.array();
        modes.add("scripted");
        modes.add("replay");
        if (liveOn) {
            modes.add("live");
        }
        out.set("modes", modes);
        return out;
    }

    private synchronized Optional<BudgetMonitor> budgetMonitor() {
        if (budget == null) {
            final Optional<LLMConfig> c = runs.config();
            if (c.isEmpty()) {
                return Optional.empty();
            }
            budget = runs.budgetMonitor(c.get());
        }
        return Optional.of(budget);
    }

    private ApiResponse viewerPage(RunHistory.Entry entry) {
        if (entry.state().equals("running")) {
            return error(409, "run " + entry.id + " has not finished yet");
        }
        if (!Files.isRegularFile(entry.log)) {
            return error(404, "the log of run " + entry.id + " is missing");
        }
        final ViewerDocument doc = new ViewerDocument();
        doc.add(new ViewerExporter(catalog.scenarios()).exportLog(entry.log, entry.logName, new ViewerExporter.Options(entry.id, "", "")));
        doc.groupTheRest();
        return ApiResponse.html(200, ViewerPage.render(ViewerPage.builtInTemplate(), doc.toJson()));
    }
}
