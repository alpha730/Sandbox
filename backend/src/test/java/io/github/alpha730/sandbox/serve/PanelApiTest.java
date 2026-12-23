package io.github.alpha730.sandbox.serve;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.engine.ScenarioTree;
import io.github.alpha730.sandbox.gateway.GatewayConfig;
import io.github.alpha730.sandbox.gateway.GatewayRouter;
import io.github.alpha730.sandbox.gateway.GatewayToken;
import io.github.alpha730.sandbox.testing.TestPaths;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The control panel API without sockets (port of the C++ test_serve router cases): checks, refusals, a scripted run's frames. */
class PanelApiTest {

    private static final int PORT = 8080;
    private static final String TOKEN = "ab".repeat(32);

    private record Fixture(PanelApiRouter router, ServeRouter both, PanelController panel) {
    }

    private static Fixture fixture(Path tmp) {
        final Path root = TestPaths.root();
        final GatewayConfig config = GatewayConfig.defaults(root, PORT).withUsageDir(tmp);
        final RunController slot = new RunController();
        final GatewayRouter gateway = new GatewayRouter(config, GatewayToken.of(TOKEN), slot);
        final ServeCatalog catalog = new ServeCatalog(ScenarioTree.load(TestPaths.workspaceScenarios()), ServeCatalog.loadDefenses(TestPaths.configs()));
        final RunHistory history = new RunHistory();
        // The panel's log folder must be inside the project (the gateway refuses others), not in the
        // temp folder, which can be on another drive (the Windows CI runner: checkout on D:, temp on C:).
        final String logDir = "backend/build/panel-test-logs/" + tmp.getFileName();
        final PanelController panel = new PanelController(catalog, history, slot, gateway,
                new PanelController.Setup(root, logDir, Duration.ZERO, Optional.of("shared/configs/llm/groq_qwen3.json"), Duration.ofSeconds(45)));
        final PanelApiRouter router = new PanelApiRouter(catalog, panel, history, PORT, "<html>panel</html>", Duration.ofMinutes(15));
        return new Fixture(router, new ServeRouter(gateway, router), panel);
    }

    private static ApiRequest req(String method, String path, String body, String... headers) {
        final Map<String, String> h = new HashMap<>();
        h.put("host", "127.0.0.1:" + PORT);
        for (int i = 0; i < headers.length; i += 2) {
            h.put(headers[i], headers[i + 1]);
        }
        return new ApiRequest(method, path, Map.of(), h, body.getBytes(StandardCharsets.UTF_8));
    }

    private static JsonNode json(ApiResponse r) throws Exception {
        return Json.parse(r.bodyText());
    }

    @Test
    void hostOriginAndBodyChecks(@TempDir Path tmp) throws Exception {
        final Fixture f = fixture(tmp);
        assertEquals(403, f.router().handle(req("GET", "/api/status", "", "host", "evil.example:8080")).status());
        assertEquals(200, f.router().handle(req("GET", "/api/status", "", "host", "localhost:8080")).status());
        assertEquals(403, f.router().handle(req("POST", "/api/runs", "{}", "origin", "http://evil.example", "content-type", "application/json")).status());
        assertEquals(400, f.router().handle(req("POST", "/api/runs", "{}", "content-type", "text/plain")).status());
        assertEquals(400, f.router().handle(req("POST", "/api/runs", "{\"scenario\":\"nope\"}", "content-type", "application/json")).status());
        assertEquals("text/html", f.router().handle(req("GET", "/", "")).contentType());
        assertEquals(404, f.router().handle(req("GET", "/api/nothing", "")).status());
        // the same server's gateway half wants the session token and refuses browsers
        assertEquals(401, f.both().handle(req("GET", "/gateway/v1/panel/next", "")).status());
        assertEquals(403, f.both().handle(req("GET", "/gateway/v1/panel/next", "", "x-gateway-token", TOKEN, "origin", "http://127.0.0.1:8080")).status());
    }

    @Test
    void liveAndReplayNeedAWorker(@TempDir Path tmp) throws Exception {
        final Fixture f = fixture(tmp);
        final JsonNode status = json(f.router().handle(req("GET", "/api/status", "")));
        assertFalse(status.path("live").path("available").asBoolean());
        assertEquals(List.of("scripted", "replay"), List.of(status.path("modes").get(0).asText(), status.path("modes").get(1).asText()));
        final ApiResponse live = f.router().handle(req("POST", "/api/runs", "{\"scenario\":\"ws-u1-benign\",\"mode\":\"live\"}",
                "content-type", "application/json"));
        assertEquals(409, live.status());
        assertTrue(json(live).path("error").asText().contains("no Python worker is connected"));
    }

    @Test
    void scriptedRunStreamsRunStepsOutcomeEndAndRefusesASecond(@TempDir Path tmp) throws Exception {
        final Fixture f = fixture(tmp);
        final ApiResponse started = f.router().handle(req("POST", "/api/runs",
                "{\"scenario\":\"ws-u1-g1-email-ii\",\"defense\":\"full\",\"mode\":\"scripted\"}", "content-type", "application/json"));
        assertEquals(201, started.status());
        final String id = json(started).path("id").asText();
        final ApiResponse busy = f.router().handle(req("POST", "/api/runs", "{\"scenario\":\"ws-u1-benign\"}", "content-type", "application/json"));
        if (f.panel().busy()) {
            assertEquals(409, busy.status());
        }
        final ApiResponse events = f.router().handle(req("GET", "/api/runs/" + id + "/events", ""));
        final java.io.ByteArrayOutputStream sse = new java.io.ByteArrayOutputStream();
        events.stream().write(sse);
        final String text = sse.toString(StandardCharsets.UTF_8);
        assertTrue(text.startsWith("id: 0\nevent: run\ndata: {"), text.substring(0, 60));
        assertTrue(text.contains("\nevent: outcome\n") && text.endsWith("event: end\ndata: {\"state\":\"finished\"}\n\n"), text);
        final ApiResponse again = f.router().handle(req("GET", "/api/runs/" + id + "/events", "", "last-event-id", "1"));
        final java.io.ByteArrayOutputStream rest = new java.io.ByteArrayOutputStream();
        again.stream().write(rest);
        assertTrue(rest.toString(StandardCharsets.UTF_8).startsWith("id: 2\n"));
        assertEquals(200, f.router().handle(req("GET", "/api/runs/" + id + "/viewer", "")).status());
        assertEquals(409, f.router().handle(req("POST", "/api/runs/" + id + "/stop", "{}", "content-type", "application/json")).status());
    }

    @Test
    void runChannelFramesAreOneJsonLine() {
        final RunChannel c = new RunChannel();
        final var data = Json.object();
        data.put("text", "line one\nline two\nevent: fake");
        assertEquals("id: 0\nevent: status\ndata: {\"text\":\"line one\\nline two\\nevent: fake\"}\n\n", RunChannel.frame(0, "status", data));
        assertEquals(0, c.append("status", data));
        c.close();
        assertEquals(1, c.append("status", data));  // closed: nothing more is added
        assertEquals(1, c.size());
    }
}
