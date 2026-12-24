package io.github.alpha730.sandbox.web;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.engine.ScenarioTree;
import io.github.alpha730.sandbox.llm.LLMConfig;
import io.github.alpha730.sandbox.serve.ApiRequest;
import io.github.alpha730.sandbox.serve.ApiResponse;
import io.github.alpha730.sandbox.testing.TestPaths;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The read-only API without sockets: every route, and every refusal (Host, another site, method, keys). */
class DataApiRouterTest {

    private static final int PORT = 8080;

    private static DataApiRouter router(Path tmp, Optional<LLMConfig> llm) throws Exception {
        final Path root = TestPaths.root();
        return new DataApiRouter(new DataApiRouter.Setup(new ResultsCatalog(root.resolve("docs/results")),
                root.resolve("docs/parity/evidence.json"), new RunIndex(List.of(LogSource.of("cpp", RunIndexTest.logs(tmp))), tmp),
                ScenarioTree.load(TestPaths.workspaceScenarios()), () -> llm, () -> List.of(tmp.resolve("usage")), Instant::now), PORT);
    }

    private static ApiRequest get(String path, Map<String, String> query, String... headers) {
        return request("GET", path, query, headers);
    }

    private static ApiRequest request(String method, String path, Map<String, String> query, String... headers) {
        final Map<String, String> h = new HashMap<>();
        h.put("host", "127.0.0.1:" + PORT);
        for (int i = 0; i < headers.length; i += 2) {
            h.put(headers[i], headers[i + 1]);
        }
        return new ApiRequest(method, path, query, h, "{}".getBytes(StandardCharsets.UTF_8));
    }

    private static JsonNode json(ApiResponse r) throws Exception {
        assertEquals("application/json", r.contentType());
        return Json.parse(r.bodyText());
    }

    @Test
    void resultsComparisonAndParity(@TempDir Path tmp) throws Exception {
        final DataApiRouter r = router(tmp, Optional.empty());
        final ApiResponse results = r.handle(get("/api/results", Map.of()));
        assertEquals(200, results.status());
        assertEquals(4, json(results).get("sets").size());
        final JsonNode cmp = json(r.handle(get("/api/comparison", Map.of())));
        assertEquals("cpp-phase-b", cmp.get("reference").textValue());
        assertEquals("jp-phase-6", cmp.get("candidate").textValue());
        assertEquals("docs/parity/phase-6-report.md", cmp.get("report").textValue());
        assertEquals(22, cmp.get("totals").get("rows_same").asInt());
        assertEquals(124, cmp.get("totals").get("values_same").asInt());
        final JsonNode parity = json(r.handle(get("/api/parity", Map.of())));
        assertEquals(6, parity.get("phases").size());
    }

    @Test
    void theLogIndexAndOneRunByKey(@TempDir Path tmp) throws Exception {
        final DataApiRouter r = router(tmp, Optional.empty());
        final JsonNode index = json(r.handle(get("/api/logs", Map.of())));
        assertEquals(3, index.get("runs").size());
        final String key = "cpp:logs/phase-b/" + RunIndexTest.U6;
        final ApiResponse one = r.handle(get("/api/logs/run", Map.of("key", key)));
        assertEquals(200, one.status());
        final JsonNode body = json(one);
        assertEquals(key, body.get("entry").get("key").textValue());
        final JsonNode run = body.get("run");
        assertEquals("ws-u6-g4-email-nt", run.get("scenario").textValue());
        assertTrue(run.get("steps").size() > 3);
        assertTrue(run.get("outcome").get("attack_success").asBoolean());
        assertFalse(run.get("injection").get("canary").textValue().isEmpty());
        assertFalse(r.handle(get("/api/logs/run", Map.of("key", key))).bodyText().contains(tmp.toString().replace('\\', '/')),
                "an absolute temp path in the body");
    }

    @Test
    void unknownAndMissingKeysAndPathTextAreRefused(@TempDir Path tmp) throws Exception {
        final DataApiRouter r = router(tmp, Optional.empty());
        assertEquals(400, r.handle(get("/api/logs/run", Map.of())).status());
        assertEquals(404, r.handle(get("/api/logs/run", Map.of("key", "cpp:logs/nothing"))).status());
        assertEquals(404, r.handle(get("/api/logs/run", Map.of("key", "../../../Windows/win.ini"))).status());
        assertEquals(404, r.handle(get("/api/logs/run", Map.of("key", tmp.resolve("logs").resolve(RunIndexTest.U2 + ".jsonl").toString()))).status());
    }

    @Test
    void rateLimitsWithAndWithoutAConfig(@TempDir Path tmp) throws Exception {
        final JsonNode off = json(router(tmp.resolve("off"), Optional.empty()).handle(get("/api/rate-limits", Map.of())));
        assertFalse(off.get("found").asBoolean());
        final LLMConfig llm = LLMConfig.loadFile(TestPaths.root().resolve("shared/configs/llm/groq_qwen3.json"));
        final DataApiRouter r = router(tmp.resolve("on"), Optional.of(llm));
        final JsonNode on = json(r.handle(get("/api/rate-limits", Map.of("scenario", "ws-u1-benign", "confirm_once", "1"))));
        assertEquals(llm.model, on.get("model").textValue());
        assertFalse(on.get("found").asBoolean());  // nothing logged in the usage folder
        assertEquals(2 * 6 + llm.formatRetries, on.get("needed").asInt());
        assertEquals(400, r.handle(get("/api/rate-limits", Map.of("scenario", "no-such-case"))).status());
        assertEquals(400, r.handle(get("/api/rate-limits", Map.of("confirm_once", "yes"))).status());
    }

    @Test
    void hostOtherSitesAndMethodsAreRefused(@TempDir Path tmp) throws Exception {
        final DataApiRouter r = router(tmp, Optional.empty());
        for (String path : DataApiRouter.PATHS) {
            assertEquals(403, r.handle(get(path, Map.of(), "host", "evil.example:8080")).status(), path);
            assertEquals(403, r.handle(get(path, Map.of(), "origin", "http://evil.example")).status(), path);
            assertEquals(403, r.handle(get(path, Map.of(), "sec-fetch-site", "cross-site")).status(), path);
            assertEquals(405, r.handle(request("POST", path, Map.of(), "content-type", "application/json")).status(), path);
            assertEquals(405, r.handle(request("DELETE", path, Map.of())).status(), path);
        }
        assertEquals(200, r.handle(get("/api/results", Map.of(), "origin", "http://localhost:8080", "sec-fetch-site", "same-origin")).status());
        assertEquals(200, r.handle(get("/api/parity", Map.of(), "sec-fetch-site", "none")).status());
        assertTrue(json(r.handle(get("/api/results", Map.of(), "host", "evil.example"))).get("error").isTextual());
    }

    @Test
    void aBrokenResultsFolderIsA500NamingTheFile(@TempDir Path tmp) throws Exception {
        final DataApiRouter r = new DataApiRouter(new DataApiRouter.Setup(new ResultsCatalog(tmp.resolve("none")), tmp.resolve("none.json"),
                new RunIndex(List.of(), tmp), List.of(), Optional::empty, List::of, Instant::now), PORT);
        final ApiResponse res = r.handle(get("/api/results", Map.of()));
        assertEquals(500, res.status());
        assertTrue(json(res).get("error").textValue().contains("sources.json"));
        assertEquals(500, r.handle(get("/api/parity", Map.of())).status());
        assertEquals(0, json(r.handle(get("/api/logs", Map.of()))).get("runs").size());
        assertTrue(DataApiRouter.serves("/api/logs/run"));
        assertFalse(DataApiRouter.serves("/api/runs"));
    }
}
