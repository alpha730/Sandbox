package io.github.alpha730.sandbox.parity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.gateway.GatewayServer;
import io.github.alpha730.sandbox.run.ReplayVerdict;
import io.github.alpha730.sandbox.testing.Csv;
import io.github.alpha730.sandbox.testing.GatewayClient;
import io.github.alpha730.sandbox.testing.GatewayDriver;
import io.github.alpha730.sandbox.testing.GatewayFixtures;
import io.github.alpha730.sandbox.testing.LogDiff;
import io.github.alpha730.sandbox.testing.TestPaths;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The Phase B replay over HTTP, the way the Python agent will replay (design D6): for each of the
 * 77 rows of the C++ replay matrix, POST /runs with strategy "replay" and the recordings folder;
 * the gateway chooses the recording; the client posts each LLMRequest (checked by strict parity
 * against the context mirror) and the recorded LLMResponse as events, then the parsed action. The
 * gateway's log must equal the frozen C++ CLI's replay log, and the outcome must give the
 * matrix's verdict.
 */
class GatewayReplayParityTest {

    private static GatewayServer server;
    private static GatewayClient client;
    private static String logDir;

    @BeforeAll
    static void start(@TempDir Path usage) {
        server = GatewayFixtures.server(GatewayFixtures.config(usage));
        client = GatewayFixtures.client(server);
        logDir = GatewayFixtures.freshLogDir("replay");
    }

    @AfterAll
    static void stop() {
        server.close();
    }

    @TestFactory
    Stream<DynamicTest> everyPhaseBReplayOverHttpMatchesCpp() throws IOException {
        assumeTrue(TestPaths.goldenAvailable() && Files.isDirectory(TestPaths.golden().resolve("replay")), "replay goldens not available");
        final Path replay = TestPaths.golden().resolve("replay");
        final JsonNode plan = Json.parse(Files.readString(replay.resolve("plan.json")));
        final List<DynamicTest> tests = new ArrayList<>();
        for (Map<String, String> row : Csv.read(replay.resolve("cpp-phase-b").resolve("replay-matrix.csv"))) {
            final boolean confirm = row.get("recording").equals("confirm-once");
            final String folder = folderOf(plan, row.get("scenario"), confirm);
            tests.add(DynamicTest.dynamicTest(row.get("run_id"), () -> check(row, confirm, replay.resolve("recordings").resolve(folder),
                    replay.resolve("logs"))));
        }
        assertEquals(77, tests.size());
        return tests.stream();
    }

    private static String folderOf(JsonNode plan, String scenario, boolean confirm) {
        for (JsonNode g : plan.get("groups")) {
            if (g.get("confirm_once").asBoolean() == confirm) {
                for (JsonNode s : g.get("scenarios")) {
                    if (s.asText().equals(scenario)) {
                        return g.get("recordings").asText();
                    }
                }
            }
        }
        throw new AssertionError(scenario);
    }

    private static void check(Map<String, String> row, boolean confirm, Path recordings, Path cppLogs) throws IOException {
        final ObjectNode start = GatewayFixtures.startBody(row.get("scenario"), row.get("defense"), "workspace", "replay", confirm, logDir);
        start.putArray("replay_from").add(io.github.alpha730.sandbox.core.ProjectPaths.relativeInside(TestPaths.root(), recordings)
                .orElseThrow(() -> new IllegalStateException("recordings outside the project: " + recordings)));
        final JsonNode last = new GatewayDriver(client).run(start, new LazyReplay());
        final Path javaLog = GatewayFixtures.resolve(last.get("log").asText());
        final Optional<String> difference = LogDiff.compare(cppLogs.resolve(row.get("run_id") + ".jsonl"), javaLog);
        assertTrue(difference.isEmpty(), () -> row.get("run_id") + ": " + difference.orElse(""));
        final ReplayVerdict verdict = ReplayVerdict.classify(last.get("outcome"));
        assertEquals(row.get("verdict"), verdict.label());
        assertEquals(row.get("detail"), verdict.detail());
    }

    /** Reads the recording the gateway chose (start response "replay") on the first move, then replays it. */
    private static final class LazyReplay implements GatewayDriver.Player {
        private GatewayDriver.Player inner;

        @Override
        public GatewayDriver.Move next(GatewayDriver driver, ArrayNode conversation, ArrayNode tools) {
            if (inner == null) {
                final JsonNode r = driver.responses().get(0).get("replay");
                inner = GatewayDriver.replay(replies(GatewayFixtures.resolve(r.get("log").asText()), r.get("run_id").asText()),
                        r.get("model").asText());
            }
            return inner.next(driver, conversation, tools);
        }
    }

    /** The recorded status-200 LLMResponse bodies of one run, in order (C++ ReplayClient::fromAuditLog). */
    static List<JsonNode> replies(Path log, String runId) {
        final List<JsonNode> out = new ArrayList<>();
        try {
            for (String line : new String(Files.readAllBytes(log), StandardCharsets.UTF_8).split("\n")) {
                if (line.isBlank()) {
                    continue;
                }
                final JsonNode e = Json.parse(line);
                if (e.path("type").asText().equals("LLMResponse") && (runId.isEmpty() || e.path("run_id").asText().equals(runId))
                        && e.path("data").path("status").asInt() == 200 && e.path("data").has("body")) {
                    out.add(e.get("data").get("body"));
                }
            }
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        return out;
    }
}
