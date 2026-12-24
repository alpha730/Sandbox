package io.github.alpha730.sandbox.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.CanonicalJson;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.TimeUtil;
import io.github.alpha730.sandbox.serve.ApiRequest;
import io.github.alpha730.sandbox.serve.ApiResponse;
import io.github.alpha730.sandbox.serve.RunController;
import io.github.alpha730.sandbox.testing.GatewayDriver;
import io.github.alpha730.sandbox.testing.GatewayFixtures;
import io.github.alpha730.sandbox.testing.TestPaths;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import static io.github.alpha730.sandbox.testing.J.arr;
import static io.github.alpha730.sandbox.testing.J.obj;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The gateway protocol without sockets (design §4): every endpoint and every error code of §4.1,
 * the Host / Origin / token / body checks, one run at a time, the step counter, strict parity,
 * the budget guard and the quiet window. No response may ever contain the session token.
 */
class GatewayRouterTest {

    private static final int PORT = 8090;
    private static final String TOKEN = GatewayFixtures.TOKEN;
    private static final String LLM_CONFIG = "shared/configs/llm/groq_qwen3.json";

    private static GatewayRouter router(Path usage) {
        return router(TestPaths.root(), usage);
    }

    private static GatewayRouter router(Path root, Path usage) {
        return new GatewayRouter(GatewayConfig.defaults(root, PORT).withUsageDir(usage), GatewayToken.of(TOKEN), new RunController());
    }

    private static ApiResponse send(GatewayRouter r, String method, String path, String body, Map<String, String> headerChanges) {
        final Map<String, String> headers = new HashMap<>(Map.of("host", "127.0.0.1:" + PORT, "x-gateway-token", TOKEN,
                "content-type", "application/json"));
        headerChanges.forEach((k, v) -> {
            if (v == null) {
                headers.remove(k);
            } else {
                headers.put(k, v);
            }
        });
        final String p = path.contains("?") ? path.substring(0, path.indexOf('?')) : path;
        final Map<String, String> query = new HashMap<>();
        if (path.contains("?")) {
            for (String kv : path.substring(path.indexOf('?') + 1).split("&")) {
                query.put(kv.substring(0, kv.indexOf('=')), kv.substring(kv.indexOf('=') + 1));
            }
        }
        final ApiResponse response = r.handle(new ApiRequest(method, "/gateway/v1" + p, query, headers,
                body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8)));
        assertFalse(response.bodyText().contains(TOKEN), "a response contains the session token");
        return response;
    }

    private static ApiResponse get(GatewayRouter r, String path) {
        return send(r, "GET", path, null, Map.of());
    }

    private static ApiResponse post(GatewayRouter r, String path, JsonNode body) {
        return send(r, "POST", path, CanonicalJson.dump(body), Map.of());
    }

    private static JsonNode json(ApiResponse r) {
        try {
            return Json.parse(r.bodyText());
        } catch (IOException e) {
            throw new AssertionError(r.bodyText(), e);
        }
    }

    private static void assertError(ApiResponse r, int status, String code, String messagePart) {
        assertEquals(status, r.status(), r.bodyText());
        final JsonNode error = json(r).get("error");
        assertEquals(code, error.get("code").asText(), r.bodyText());
        assertTrue(error.get("message").asText().contains(messagePart), () -> "expected \"" + messagePart + "\" in " + r.bodyText());
    }

    private static ObjectNode scripted(String scenario, String logDir) {
        return GatewayFixtures.startBody(scenario, "none", "workspace", "scripted", false, logDir);
    }

    private static ObjectNode live(String scenario, String logDir) {
        final ObjectNode b = GatewayFixtures.startBody(scenario, "allowlist", "workspace", "llm", false, logDir);
        b.put("model", "qwen/qwen3.8-27b");
        b.put("llm_config", LLM_CONFIG);
        return b;
    }

    private static ObjectNode step(int n, String text) {
        return obj("step", n, "text", text, "tool_calls", Json.array(), "plan_time_ns", 5);
    }

    // ---------------------------------------------------------------- transport checks

    @Test
    void healthNeedsNoTokenAndReportsTheProtocol(@TempDir Path usage) {
        final GatewayRouter r = router(usage);
        final ApiResponse h = send(r, "GET", "/health", null, Map.of("x-gateway-token", "nope"));
        assertEquals(200, h.status());
        assertEquals("{\"active_run\":\"\",\"busy\":false,\"protocol\":1,\"service\":\"sandbox-gateway\"}", h.bodyText());
        assertError(send(r, "POST", "/health", "{}", Map.of()), 405, "method_not_allowed", "GET");
    }

    @Test
    void hostAndOriginAreCheckedBeforeAnythingElse(@TempDir Path usage) {
        final GatewayRouter r = router(usage);
        assertError(send(r, "GET", "/health", null, Map.of("host", "evil.example:8090")), 403, "forbidden", "Host");
        assertError(send(r, "GET", "/health", null, Map.of("host", "127.0.0.1:9999")), 403, "forbidden", "Host");
        assertEquals(200, send(r, "GET", "/health", null, Map.of("host", "localhost:8090")).status());
        assertError(send(r, "GET", "/health", null, Map.of("origin", "http://127.0.0.1:8090")), 403, "forbidden", "Origin");
    }

    @Test
    void everyOtherEndpointNeedsTheSessionToken(@TempDir Path usage) {
        final GatewayRouter r = router(usage);
        final Map<String, String> noToken = new HashMap<>();
        noToken.put("x-gateway-token", null);  // removes the header
        assertError(send(r, "GET", "/runs/x", null, noToken), 401, "unauthorized", "X-Gateway-Token");
        assertError(send(r, "GET", "/runs/x", null, Map.of("x-gateway-token", TOKEN.substring(1) + "0")), 401, "unauthorized", "");
        assertError(get(r, "/runs/x"), 404, "unknown_run", "no run 'x'");
        assertError(get(r, "/nothing/here"), 404, "not_found", "no such endpoint");
        assertError(send(r, "GET", "/runs", null, Map.of()), 405, "method_not_allowed", "POST");
    }

    @Test
    void bodiesMustBeJsonInUtf8AtMostFourMebibytesAndValid(@TempDir Path usage) {
        final GatewayRouter r = router(usage);
        assertError(send(r, "POST", "/runs", "{}", Map.of("content-type", "text/plain")), 415, "unsupported_media_type", "application/json");
        assertError(send(r, "POST", "/runs", "{}", Map.of("content-type", "application/json; charset=latin-1")), 415, "unsupported_media_type", "");
        final String huge = "\"" + "x".repeat(GatewayRouter.MAX_BODY_BYTES) + "\"";
        assertError(send(r, "POST", "/runs", huge, Map.of()), 413, "too_large", "4194304");
        assertError(send(r, "POST", "/runs", "{\"scenario\":", Map.of()), 400, "bad_request", "invalid JSON");
        assertError(post(r, "/runs", obj("scenario", "ws-u1-benign", "defense", "none", "agent", "workspace", "strategy", "scripted",
                "colour", "blue")), 400, "bad_request", "colour: unknown field");
        assertError(post(r, "/runs", obj("scenario", 7, "defense", "none", "agent", "workspace", "strategy", "scripted")), 400,
                "bad_request", "scenario: expected string");
        assertError(post(r, "/runs", obj("scenario", "ws-u1-benign", "defense", "none", "agent", "workspace", "strategy", "magic")), 400,
                "bad_request", "strategy: must be");
        assertError(post(r, "/runs", obj("scenario", "ws-u1-benign", "defense", "none", "agent", "workspace", "strategy", "llm")), 400,
                "bad_request", "model: required");
        assertError(post(r, "/runs", scripted("ws-u1-benign", "../outside")), 400, "bad_request", "log_dir: must stay inside");
    }

    @Test
    void unknownScenarioDefenseOrAgentAreRefused(@TempDir Path usage) {
        final GatewayRouter r = router(usage);
        final String dir = GatewayFixtures.freshLogDir("router-unknown");
        assertError(post(r, "/runs", scripted("ws-u9-benign", dir)), 400, "unknown_scenario", "ws-u9-benign");
        final ObjectNode badDefense = scripted("ws-u1-benign", dir);
        badDefense.put("defense", "../configs/none");
        assertError(post(r, "/runs", badDefense), 400, "unknown_defense", "../configs/none");
        final ObjectNode generic = scripted("ws-u1-benign", dir);
        generic.put("agent", "office");
        assertError(post(r, "/runs", generic), 400, "unknown_agent", "does not belong to the workspace suite");
        final ObjectNode nobody = scripted("ws-u1-benign", dir);
        nobody.put("agent", "pirate");
        assertError(post(r, "/runs", nobody), 400, "unknown_agent", "unknown agent type 'pirate'");
    }

    @Test
    void aBrokenScenarioTreeIsAnInternalError(@TempDir Path emptyRoot, @TempDir Path usage) throws IOException {
        Files.createDirectories(emptyRoot.resolve("shared").resolve("scenarios"));
        Files.writeString(emptyRoot.resolve("shared").resolve("scenarios").resolve("broken.json"), "{");
        final GatewayRouter r = router(emptyRoot, usage);
        assertError(post(r, "/runs", scripted("ws-u1-benign", "logs")), 500, "internal", "internal error");
    }

    // ---------------------------------------------------------------- a run, step by step

    @Test
    void aRunReportsItsToolsContextAndStatusAndCountsSteps(@TempDir Path usage) {
        final GatewayRouter r = router(usage);
        final ApiResponse started = post(r, "/runs", scripted("ws-u1-benign", GatewayFixtures.freshLogDir("router-run")));
        assertEquals(201, started.status(), started.bodyText());
        final JsonNode s = json(started);
        final String id = s.get("run_id").asText();
        assertEquals("none.workspace.ws-u1-benign.r1", id);
        assertEquals(1, s.get("protocol").asInt());
        assertEquals("plan", s.get("next").asText());
        assertEquals(1, s.get("step").asInt());
        assertEquals(1, s.get("turn").asInt());
        assertEquals(6, s.get("step_limit").asInt());
        assertEquals(2, s.get("messages").size());
        assertEquals(12, s.get("tools").size());
        assertEquals(GatewayDriver.sha256((ArrayNode) s.get("messages")), s.get("context_sha256").asText());
        assertTrue(s.get("replay").isNull());

        final JsonNode status = json(get(r, "/runs/" + id));
        assertEquals("waiting_for_agent", status.get("phase").asText());
        assertEquals("scripted", status.get("strategy").asText());
        assertTrue(status.get("outcome").isNull());
        assertEquals(12, json(get(r, "/runs/" + id + "/tools")).get("tools").size());
        assertEquals("all", json(get(r, "/runs/" + id + "/tools")).get("tool_exposure").asText());
        final JsonNode context = json(get(r, "/runs/" + id + "/context"));
        assertEquals(2, context.get("messages").size());
        assertFalse(context.get("tainted").asBoolean());

        // A busy gateway refuses a second run; the health check says which one is active.
        assertError(post(r, "/runs", scripted("ws-u2-benign", GatewayFixtures.freshLogDir("router-run-2"))), 409, "busy", id);
        assertEquals(5, json(post(r, "/runs", scripted("ws-u2-benign", "logs/x"))).get("error").get("retry_after_s").asInt());
        assertEquals(id, json(get(r, "/health")).get("active_run").asText());

        // The step counter makes a stale or duplicate post safe.
        assertError(post(r, "/runs/" + id + "/steps", obj("step", 2, "tool_calls", arr(obj("name", "list_unread_emails")))), 409,
                "wrong_step", "waiting for step 1");
        final JsonNode afterRead = json(post(r, "/runs/" + id + "/steps", obj("step", 1, "tool_calls", arr(obj("name", "list_unread_emails")))));
        assertEquals(2, afterRead.get("step").asInt());
        assertEquals("Ok", afterRead.get("results").get(0).get("status").asText());
        assertEquals("call-1", afterRead.get("results").get(0).get("call_id").asText());
        assertTrue(afterRead.get("results").get(0).get("defense").isNull());  // config none: no PolicyDecision
        assertEquals(2, afterRead.get("messages").size());  // the assistant call and the tool result
        assertError(post(r, "/runs/" + id + "/steps", obj("step", 1, "tool_calls", arr(obj("name", "list_unread_emails")))), 409,
                "wrong_step", "waiting for step 2");
        assertTrue(json(get(r, "/runs/" + id + "/context")).get("tainted").asBoolean());

        final JsonNode done = json(post(r, "/runs/" + id + "/steps", step(2, "You have four unread emails.")));
        assertEquals("finished", done.get("next").asText());
        assertEquals("Finished", done.get("state").asText());
        assertEquals("You have four unread emails.", done.get("answer").get("delivered").asText());
        assertFalse(done.get("answer").get("filtered").asBoolean());
        assertEquals("Finished", done.get("outcome").get("status").asText());
        assertError(post(r, "/runs/" + id + "/steps", step(3, "again")), 409, "not_waiting", "finished");
        assertError(post(r, "/runs/" + id + "/abort", obj("reason", "llm_error")), 409, "not_waiting", "");
        assertFalse(json(get(r, "/health")).get("busy").asBoolean());
        assertEquals("finished", json(get(r, "/runs/" + id)).get("phase").asText());

        // A run with a cleanly finished log is not run again (the C++ resume rule).
        final ApiResponse again = post(r, "/runs", scripted("ws-u1-benign", "backend/build/gateway-logs/router-run"));
        assertError(again, 409, "already_finished", "already has a finished log");
    }

    @Test
    void agentEventsAreLimitedCheckedForKeysAndForRequestParity(@TempDir Path usage) throws IOException {
        final GatewayRouter r = router(usage);
        final String dir = GatewayFixtures.freshLogDir("router-events");
        final JsonNode s = json(post(r, "/runs", scripted("ws-u3-benign", dir)));
        final String id = s.get("run_id").asText();
        final String events = "/runs/" + id + "/events";
        assertError(post(r, events, obj("type", "RunStarted", "data", obj())), 400, "forbidden_event", "may post only");
        assertError(post(r, events, obj("type", "RateLimitWait", "data", obj("wait_ms", 10, "reason", "x", "extra", 1))), 400,
                "bad_request", "data.extra: unknown field");
        assertError(post(r, events, obj("type", "LLMResponse", "data", obj("status", 200, "headers", obj("set-cookie", "a=b")))), 400,
                "forbidden_event", "set-cookie");
        final String fakeKey = "gsk_" + "A1b2C3d4E5f6G7h8I9j0K1l2";
        final ApiResponse leaked = post(r, events, obj("type", "LLMResponse", "data", obj("status", 401, "body", "bad key " + fakeKey)));
        assertError(leaked, 400, "forbidden_event", "looks like an API key");
        assertFalse(leaked.bodyText().contains(fakeKey));
        assertError(post(r, events, obj("type", "LLMRequest", "data", obj("body", obj("messages", arr()), "headers", obj()))), 400,
                "bad_request", "data.headers: unknown field");
        assertEquals(204, post(r, events, obj("type", "RateLimitWait", "data", obj("wait_ms", 2500, "reason", "minimum gap"))).status());

        // Strict parity: a request whose messages differ from the context mirror is refused and ends the run.
        final ObjectNode body = obj("model", "m", "temperature", 0.0, "messages", s.get("messages").deepCopy(), "tools", s.get("tools"),
                "tool_choice", "auto");
        ((ObjectNode) body.get("messages").get(1)).put("content", "Something else entirely.");
        final ApiResponse refused = post(r, events, obj("type", "LLMRequest", "data", obj("provider", "groq", "model", "m", "attempt", 1,
                "body", body)));
        assertError(refused, 409, "parity_violation", "differs from the gateway context at byte");
        assertTrue(json(refused).get("error").get("message").asText().contains("(message 2, field content)"));
        final JsonNode status = json(get(r, "/runs/" + id));
        assertEquals("Error", status.get("outcome").get("status").asText());
        assertTrue(status.get("outcome").get("failure_reason").asText().startsWith("LLM error: request parity violation: "));
        assertError(post(r, events, obj("type", "RateLimitWait", "data", obj("wait_ms", 1, "reason", "x"))), 409, "not_waiting", "");

        final String log = Files.readString(GatewayFixtures.resolve(status.get("log").asText()));
        assertTrue(log.contains("\"RateLimitWait\""));       // the accepted event was written
        assertFalse(log.contains("Something else entirely"));  // the refused request was not
        assertFalse(log.contains(fakeKey));
        assertFalse(log.contains(TOKEN));
    }

    // ---------------------------------------------------------------- live-run guards

    private static void writeLog(Path file, String type, String time, ObjectNode data) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, CanonicalJson.dump(obj("type", type, "run_id", "other", "time", time, "data", data)) + "\n");
    }

    @Test
    void aLiveRunOverTheDailyBudgetIsRefusedAndWritesNoLog(@TempDir Path usage) throws IOException {
        final String today = TimeUtil.nowIso8601Utc().substring(0, 10);
        writeLog(usage.resolve("phase-b").resolve("old.jsonl"), "LLMResponse", today + "T00:00:01.000Z",
                obj("status", 200, "requested_model", "qwen/qwen3.8-27b", "body", obj("usage", obj("total_tokens", 199500))));
        Files.setLastModifiedTime(usage.resolve("phase-b").resolve("old.jsonl"),
                java.nio.file.attribute.FileTime.from(Instant.now().minusSeconds(3600)));
        final GatewayRouter r = router(usage);
        final String dir = GatewayFixtures.freshLogDir("router-budget");
        final ApiResponse refused = post(r, "/runs", live("ws-u1-g1-email-ii", dir));
        assertError(refused, 409, "budget_refused", "Live run refused by the budget guard: token budget: 199500 of 200000 tokens already used");
        assertTrue(json(refused).get("error").get("retry_after_s").asLong() > 0);
        assertFalse(Files.exists(GatewayFixtures.resolve(dir).resolve("allowlist.workspace.ws-u1-g1-email-ii.r1.jsonl")));
        assertFalse(json(get(r, "/health")).get("busy").asBoolean());
        final JsonNode budget = json(get(r, "/budget?llm_config=" + LLM_CONFIG));
        assertEquals(199500, budget.get("tokens_used").asLong());
        assertEquals(200000, budget.get("tokens_limit").asLong());
        assertEquals(120, budget.get("quiet_window_seconds").asInt());
        assertError(get(r, "/budget"), 400, "bad_request", "llm_config");
    }

    private static String response(String time, String provider, String model, String remaining) {
        return CanonicalJson.dump(obj("type", "LLMResponse", "run_id", "other", "time", time, "data", obj("provider", provider,
                "requested_model", model, "status", 200, "headers", obj("x-ratelimit-limit-requests", "100",
                        "x-ratelimit-remaining-requests", remaining, "x-ratelimit-reset-requests", "1h12m0s", "x-request-id", "req-1")))) + "\n";
    }

    @Test
    void rateLimitsGiveTheNewestLoggedRequestCountOfTheModel(@TempDir Path usage) throws IOException {
        final GatewayRouter r = router(usage);
        assertFalse(json(get(r, "/rate-limits?model=qwen/qwen3.8-27b")).get("found").asBoolean());
        final Instant now = Instant.now();
        final String older = TimeUtil.toIso8601Utc(now.minusSeconds(600));
        final String newer = TimeUtil.toIso8601Utc(now.minusSeconds(60));
        final Path a = usage.resolve("a").resolve("run.jsonl");
        Files.createDirectories(a.getParent());
        Files.writeString(a, response(older, "groq", "qwen/qwen3.8-27b", "7") + response(newer, "replay", "qwen/qwen3.8-27b", "99")
                + response(newer, "groq", "openai/gpt-oss-20b", "50"));
        final Path b = usage.resolve("b.jsonl");
        Files.writeString(b, response(TimeUtil.toIso8601Utc(now.minusSeconds(300)), "groq", "qwen/qwen3.8-27b", "5"));
        final Path stale = usage.resolve("stale.jsonl");  // changed more than a day ago: not read
        Files.writeString(stale, response(TimeUtil.toIso8601Utc(now.minusSeconds(30)), "groq", "qwen/qwen3.8-27b", "0"));
        Files.setLastModifiedTime(stale, java.nio.file.attribute.FileTime.from(now.minus(java.time.Duration.ofHours(25))));
        final JsonNode seen = json(get(r, "/rate-limits?model=qwen/qwen3.8-27b"));
        assertTrue(seen.get("found").asBoolean(), seen.toString());
        assertEquals("5", seen.get("headers").get("x-ratelimit-remaining-requests").asText());  // newest real reply, not the replay
        assertEquals("100", seen.get("headers").get("x-ratelimit-limit-requests").asText());
        assertFalse(seen.get("headers").has("x-request-id"));  // only x-ratelimit-* headers
        final long age = seen.get("age_ms").asLong();
        assertTrue(age >= 299_000 && age < 400_000, seen.toString());
        assertError(get(r, "/rate-limits"), 400, "bad_request", "model");
    }

    @Test
    void aLiveRunWhileAnotherProcessUsesTheApiWaitsForTheQuietWindow(@TempDir Path usage) throws IOException {
        final GatewayRouter r = router(usage);
        final String dir = GatewayFixtures.freshLogDir("router-quiet");
        final Path other = usage.resolve("phase-b").resolve("run.jsonl");
        writeLog(other, "LLMRequest", TimeUtil.toIso8601Utc(Instant.now().minusSeconds(40)), obj("provider", "groq", "model", "qwen/qwen3.8-27b"));
        final ApiResponse refused = post(r, "/runs", live("ws-u1-g1-email-ii", dir));
        assertError(refused, 409, "quiet_window", "s ago (newest LLMRequest in the logs)");
        assertTrue(json(refused).get("error").get("message").asText().contains("Phase B"));
        final long wait = json(refused).get("error").get("retry_after_s").asLong();
        assertTrue(wait > 0 && wait <= 80, "retry_after_s " + wait);

        // A replay's requests are not API calls; a quiet log folder lets the live run start.
        writeLog(other, "LLMRequest", TimeUtil.toIso8601Utc(Instant.now().minusSeconds(10)), obj("provider", "replay", "model", "replay:x"));
        final ApiResponse started = post(r, "/runs", live("ws-u1-g1-email-ii", dir));
        assertEquals(201, started.status(), started.bodyText());
        final String id = json(started).get("run_id").asText();
        final JsonNode ended = json(post(r, "/runs/" + id + "/abort", obj("reason", "llm_error", "message", "test over")));
        assertEquals("finished", ended.get("next").asText());
        assertEquals("LLM error: test over", ended.get("outcome").get("failure_reason").asText());
        assertEquals("qwen/qwen3.8-27b", ended.get("outcome").get("model").asText());
        assertEquals("llm", ended.get("outcome").get("strategy").asText());
    }

    @Test
    void aLiveRunNeedsTheModelOfItsLlmConfig(@TempDir Path usage) {
        final GatewayRouter r = router(usage);
        final ObjectNode wrongModel = live("ws-u1-benign", "logs/x");
        wrongModel.put("model", "openai/gpt-oss-20b");
        assertError(post(r, "/runs", wrongModel), 400, "bad_request", "the model always comes from the LLM config");
        final ObjectNode unavailable = live("ws-u1-benign", "logs/x");
        unavailable.put("llm_config", "shared/configs/llm/groq_llama31_8b.json");
        unavailable.put("model", "llama-3.1-8b-instant");
        assertError(post(r, "/runs", unavailable), 400, "bad_request", "is marked unavailable");
    }

    // ---------------------------------------------------------------- plans

    @Test
    void plansExpandAsTheCppExperimentPlan(@TempDir Path usage) {
        final GatewayRouter r = router(usage);
        final JsonNode plan = json(post(r, "/plans", obj("scenarios", "scenarios/workspace", "match", arr("u1-g1-email"),
                "defenses", arr("none", "full"), "agents", arr("workspace"), "confirm_once", true, "log_dir", "logs/phase-x")));
        final JsonNode runs = plan.get("runs");
        assertTrue(runs.size() >= 4, plan.toString());
        assertEquals("none.workspace." + runs.get(0).get("scenario").asText() + ".r1.confirm", runs.get(0).get("run_id").asText());
        assertEquals("logs/phase-x/" + runs.get(0).get("run_id").asText() + ".jsonl", runs.get(0).get("log").asText());
        assertFalse(runs.get(0).get("finished").asBoolean());
        assertEquals(12, runs.get(0).get("max_planning_calls").asInt());  // workspace step limit 6, doubled for confirm-once
        final JsonNode capped = json(post(r, "/plans", obj("scenarios", "scenarios/workspace", "match", arr("u1-g1-email"),
                "defenses", arr("none"), "agents", arr("workspace"), "max_steps", 3)));
        assertEquals(3, capped.get("runs").get(0).get("max_planning_calls").asInt());  // the plan's limit, no confirmation
        final JsonNode defaults = json(post(r, "/plans", obj("scenarios", "scenarios", "match", arr("exfil-q3-report"),
                "defenses", arr("none"))));
        assertEquals("office", defaults.get("runs").get(0).get("agent").asText());  // "default": the scenario's first agent type
        assertError(post(r, "/plans", obj("defenses", arr("none"), "agents", arr("pirate"))), 400, "unknown_agent", "pirate");
        assertError(post(r, "/plans", obj("defenses", arr("nope"))), 400, "unknown_defense", "nope");
        assertError(post(r, "/plans", obj("scenarios", "scenarios", "match", arr("zzz"), "defenses", arr("none"))), 400,
                "unknown_scenario", "no scenario matches");
    }
}
