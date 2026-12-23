package io.github.alpha730.sandbox.parity;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.agents.ScriptedStrategy;
import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.engine.ScenarioTree;
import io.github.alpha730.sandbox.gateway.GatewayServer;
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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Phase 3 "done when": a test client completes full scripted runs over HTTP, with logs identical
 * to C++. Every run of the C++ scripted grid (2 × 1,370: every scenario × every config × each agent
 * type of its suite, plain and confirm-once) is played through a real 127.0.0.1 socket: POST
 * /runs (strategy "scripted"), then /steps with the scenario's ScriptedStrategy deciding each
 * action from the conversation the gateway returned. The gateway's log must equal the frozen C++
 * CLI's (LogDiff, design §6.4).
 */
class GatewayScriptedParityTest {

    private static GatewayServer server;
    private static GatewayClient client;
    private static Map<String, Scenario> scenarios;
    private static String logDir;

    @BeforeAll
    static void start(@TempDir Path usage) {
        server = GatewayFixtures.server(GatewayFixtures.config(usage));
        client = GatewayFixtures.client(server);
        scenarios = ScenarioTree.load(TestPaths.scenarios()).stream().collect(Collectors.toMap(Scenario::id, Function.identity()));
        logDir = GatewayFixtures.freshLogDir("scripted-grid");
    }

    @AfterAll
    static void stop() {
        server.close();
    }

    @TestFactory
    Stream<DynamicTest> plainRunsOverHttpMatchCpp() throws IOException {
        return testsFor("plain", false);
    }

    @TestFactory
    Stream<DynamicTest> confirmOnceRunsOverHttpMatchCpp() throws IOException {
        return testsFor("confirm", true);
    }

    private Stream<DynamicTest> testsFor(String mode, boolean confirm) throws IOException {
        assumeTrue(TestPaths.goldenAvailable(), "C++ golden logs not available");
        final Path logs = TestPaths.golden().resolve("scripted").resolve(mode).resolve("logs");
        final List<Path> golden;
        try (Stream<Path> files = Files.list(logs)) {
            golden = files.filter(p -> p.toString().endsWith(".jsonl")).sorted().toList();
        }
        assertEquals(1370, golden.size());
        return golden.stream().map(log -> DynamicTest.dynamicTest(log.getFileName().toString(), () -> compare(log, confirm)));
    }

    private static void compare(Path cppLog, boolean confirm) {
        final String name = cppLog.getFileName().toString();
        final String[] parts = name.substring(0, name.length() - ".jsonl".length()).split("\\.");
        final Scenario scenario = scenarios.get(parts[2]);
        final JsonNode last = new GatewayDriver(client).run(
                GatewayFixtures.startBody(scenario.id(), parts[0], parts[1], "scripted", confirm, logDir),
                GatewayDriver.strategy(new ScriptedStrategy(scenario.script())));
        assertEquals("finished", last.get("next").asText());
        final Path javaLog = GatewayFixtures.resolve(last.get("log").asText());
        final Optional<String> difference = LogDiff.compare(cppLog, javaLog);
        assertTrue(difference.isEmpty(), () -> name + ": " + difference.orElse(""));
    }
}
