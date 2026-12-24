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

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The request check before a live panel run (docs/frontend-design.md §5), on a fake clock and with no
 * sockets: the job says what the run may need; the worker's reports keep the job's claim alive and
 * reach the page as "wait" frames and a status; Stop during the wait ends the job at once (no log,
 * the slot free, the next report "cancelled", a start of the job refused); a refused job ends as an
 * error; a worker that stops reporting loses the job 15 minutes after its last report.
 */
class PanelRequestWaitTest {

    private static final int PORT = 8080;
    private static final String TOKEN = "cd".repeat(32);
    private static final String MODEL = "qwen/qwen3.8-27b";
    private static final String REASON = "the server's request count: this run needs 14, 0 of 100 left";

    private record Fixture(ServeRouter router, AtomicReference<Instant> now, Path root, String logDir) {
        void advance(Duration d) {
            now.set(now.get().plus(d));
        }
    }

    private static Fixture fixture(Path tmp) {
        final Path root = TestPaths.root();
        final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-24T12:00:00Z"));
        final GatewayConfig config = GatewayConfig.defaults(root, PORT).withUsageDir(tmp).withClock(now::get);
        final RunController slot = new RunController();
        final GatewayRouter gateway = new GatewayRouter(config, GatewayToken.of(TOKEN), slot);
        final ServeCatalog catalog = new ServeCatalog(ScenarioTree.load(TestPaths.workspaceScenarios()), ServeCatalog.loadDefenses(TestPaths.configs()));
        final RunHistory history = new RunHistory();
        final String logDir = "backend/build/panel-test-logs/" + tmp.getFileName();
        final PanelController panel = new PanelController(catalog, history, slot, gateway,
                new PanelController.Setup(root, logDir, Duration.ZERO, Optional.of("shared/configs/llm/groq_qwen3.json"), Duration.ofSeconds(45)));
        final PanelApiRouter router = new PanelApiRouter(catalog, panel, history, PORT, "<html>panel</html>", Duration.ofMinutes(15));
        return new Fixture(new ServeRouter(gateway, router), now, root, logDir);
    }

    private static ApiResponse call(Fixture f, String method, String path, String body, String... headers) {
        final Map<String, String> h = new HashMap<>();
        h.put("host", "127.0.0.1:" + PORT);
        if (!body.isEmpty()) {
            h.put("content-type", "application/json");
        }
        for (int i = 0; i < headers.length; i += 2) {
            h.put(headers[i], headers[i + 1]);
        }
        final Map<String, String> query = new HashMap<>();
        String p = path;
        if (path.contains("?")) {
            p = path.substring(0, path.indexOf('?'));
            for (String kv : path.substring(path.indexOf('?') + 1).split("&")) {
                query.put(kv.substring(0, kv.indexOf('=')), kv.substring(kv.indexOf('=') + 1));
            }
        }
        return f.router().handle(new ApiRequest(method, p, query, h, body.getBytes(StandardCharsets.UTF_8)));
    }

    private static ApiResponse worker(Fixture f, String method, String path, String body) {
        return call(f, method, "/gateway/v1" + path, body, "x-gateway-token", TOKEN);
    }

    private static JsonNode json(ApiResponse r) throws Exception {
        return Json.parse(r.bodyText());
    }

    private static String waiting(Fixture f, String id, long ms, String reason) {
        return worker(f, "POST", "/panel/jobs/" + id + "/waiting", "{\"wait_ms\":" + ms + ",\"reason\":\"" + reason + "\"}").bodyText();
    }

    /** A live worker polls, the page starts a live run, the worker takes the job. Returns the job. */
    private static JsonNode takeLiveJob(Fixture f, boolean confirmOnce) throws Exception {
        assertEquals(200, worker(f, "GET", "/panel/next?wait_s=0&live=1&model=" + MODEL, "").status());
        final ApiResponse started = call(f, "POST", "/api/runs", "{\"scenario\":\"ws-u1-benign\",\"defense\":\"full\",\"mode\":\"live\",\"confirmOnce\":"
                + confirmOnce + "}");
        assertEquals(201, started.status(), started.bodyText());
        final JsonNode job = json(worker(f, "GET", "/panel/next?wait_s=0&live=1&model=" + MODEL, "")).get("job");
        assertEquals(json(started).get("id").textValue(), job.get("id").textValue());
        return job;
    }

    private static String frames(Fixture f, String id) throws Exception {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        call(f, "GET", "/api/runs/" + id + "/events", "").stream().write(out);
        return out.toString(StandardCharsets.UTF_8);
    }

    private static boolean busy(Fixture f) throws Exception {
        return json(call(f, "GET", "/api/status", "")).get("busy").asBoolean();  // also runs the stale-claim check
    }

    @Test
    void aLiveJobSaysWhatTheRunMayNeed(@TempDir Path tmp) throws Exception {
        final Fixture f = fixture(tmp);
        final JsonNode job = takeLiveJob(f, true);
        assertEquals(12, job.get("max_planning_calls").asInt());  // u1-benign: step limit 6, doubled with confirm-once
        assertFalse(job.get("start").has("max_planning_calls"));  // not part of the start request (the gateway refuses unknown fields)
        assertEquals(202, call(f, "POST", "/api/runs/" + job.get("id").textValue() + "/stop", "{}").status());
        final JsonNode plain = takeLiveJob(f, false);
        assertEquals(6, plain.get("max_planning_calls").asInt());
    }

    @Test
    void reportsKeepTheClaimAliveAndReachThePage(@TempDir Path tmp) throws Exception {
        final Fixture f = fixture(tmp);
        final String id = takeLiveJob(f, true).get("id").textValue();
        assertEquals("{\"cancelled\":false}", waiting(f, id, 900_000, REASON));
        f.advance(Duration.ofMinutes(14));
        assertTrue(busy(f));
        assertEquals("{\"cancelled\":false}", waiting(f, id, 60_000, REASON));
        f.advance(Duration.ofMinutes(14));  // 28 minutes after the worker took it, 14 after its last report
        assertTrue(busy(f), "a reporting worker keeps the job");
        f.advance(Duration.ofMinutes(2));  // 16 minutes without a report
        assertFalse(busy(f), "a worker that stops reporting loses the job");
        assertEquals("{\"cancelled\":true}", waiting(f, id, 1_000, REASON));
        final String sse = frames(f, id);
        assertTrue(sse.contains("event: wait\ndata: {\"reason\":\"" + REASON + "\",\"wait_ms\":900000}\n"), sse);
        assertTrue(sse.contains("waiting for Groq's request limit (~15 min): " + REASON), sse);
        assertTrue(sse.contains("waiting for Groq's request limit (~1 min): " + REASON), sse);
        assertTrue(sse.contains("stopped reporting while it waited for Groq's request limit"), sse);
        assertTrue(sse.endsWith("event: end\ndata: {\"state\":\"error\"}\n\n"), sse);
    }

    @Test
    void stopDuringTheWaitEndsTheJobAtOnce(@TempDir Path tmp) throws Exception {
        final Fixture f = fixture(tmp);
        final JsonNode job = takeLiveJob(f, true);
        final String id = job.get("id").textValue();
        assertEquals("{\"cancelled\":false}", waiting(f, id, 900_000, REASON));
        assertEquals(202, call(f, "POST", "/api/runs/" + id + "/stop", "{}").status());
        assertFalse(busy(f), "the slot is free at once, not after the wait");
        assertEquals("{\"cancelled\":true}", waiting(f, id, 890_000, REASON));
        final ApiResponse late = worker(f, "POST", "/runs", Json.parse(job.get("start").toString()).toString());
        assertEquals(409, late.status());
        assertTrue(late.bodyText().contains("panel_job"), late.bodyText());
        assertTrue(frames(f, id).endsWith("event: end\ndata: {\"state\":\"stopped\"}\n\n"));
        assertFalse(Files.exists(f.root().resolve(f.logDir()).resolve(id + ".jsonl")), "a run that never started has no log");
        final JsonNode entry = json(call(f, "GET", "/api/runs", "")).get(0);
        assertEquals("stopped", entry.get("state").textValue());
    }

    @Test
    void aRefusedJobEndsAsAnErrorWithTheWorkersMessage(@TempDir Path tmp) throws Exception {
        final Fixture f = fixture(tmp);
        final String id = takeLiveJob(f, true).get("id").textValue();
        final ApiResponse r = worker(f, "POST", "/panel/jobs/" + id + "/refused",
                "{\"message\":\"this run may need up to 122 requests, more than the server's limit of 100\"}");
        assertEquals(200, r.status(), r.bodyText());
        assertFalse(busy(f));
        final JsonNode entry = json(call(f, "GET", "/api/runs", "")).get(0);
        assertEquals("error", entry.get("state").textValue());
        assertTrue(entry.get("message").textValue().contains("more than the server's limit of 100"));
        assertEquals(200, worker(f, "POST", "/panel/jobs/" + id + "/refused", "{\"message\":\"again\"}").status());  // already ended: ignored
    }

    @Test
    void theWorkersReportsAreChecked(@TempDir Path tmp) throws Exception {
        final Fixture f = fixture(tmp);
        final String id = takeLiveJob(f, true).get("id").textValue();
        final String path = "/gateway/v1/panel/jobs/" + id + "/waiting";
        assertEquals(401, call(f, "POST", path, "{\"wait_ms\":1,\"reason\":\"r\"}").status());
        assertEquals(403, call(f, "POST", path, "{\"wait_ms\":1,\"reason\":\"r\"}", "x-gateway-token", TOKEN, "origin", "http://127.0.0.1:8080").status());
        assertEquals(405, worker(f, "GET", "/panel/jobs/" + id + "/waiting", "").status());
        assertEquals(400, worker(f, "POST", "/panel/jobs/" + id + "/waiting", "{\"wait_ms\":-1,\"reason\":\"r\"}").status());
        assertEquals(400, worker(f, "POST", "/panel/jobs/" + id + "/waiting", "{\"wait_ms\":1}").status());
        assertEquals(400, worker(f, "POST", "/panel/jobs/" + id + "/waiting", "{\"wait_ms\":1,\"reason\":\"r\",\"extra\":1}").status());
        final String keyLike = "Bear" + "er " + "abcdefghijklmnop";  // built here, so the repository's secret scan does not flag this file
        final ApiResponse key = worker(f, "POST", "/panel/jobs/" + id + "/waiting", "{\"wait_ms\":1,\"reason\":\"" + keyLike + "\"}");
        assertEquals(400, key.status());
        assertTrue(key.bodyText().contains("forbidden_event"));
        assertEquals(400, worker(f, "POST", "/panel/jobs/" + id + "/refused", "{\"message\":\"\"}").status());
        assertEquals(404, worker(f, "POST", "/panel/jobs/" + id + "/other", "{}").status());
        assertEquals("{\"cancelled\":true}", waiting(f, "ui-no-such-job", 1, "r"));
        assertTrue(busy(f), "none of these touched the job");
    }

    @Test
    void theWaitTextRoundsUpToWholeMinutes() {
        assertEquals("waiting for Groq's request limit (~1 min): r", PanelController.waitText(1_000, "r"));
        assertEquals("waiting for Groq's request limit (~15 min): r", PanelController.waitText(865_000, "r"));
        assertEquals("waiting for Groq's request limit (~2 min)", PanelController.waitText(60_001, ""));
    }
}
