package io.github.alpha730.sandbox.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.JsonField;
import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.security.DefenseConfig;
import io.github.alpha730.sandbox.testing.DefenseFixtures;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import static io.github.alpha730.sandbox.testing.J.obj;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The response that ends a run is built only after the run slot was released and the log closed.
 * The release callback here is deliberately slow (it stands for a slow release in the run's own
 * cleanup, not for a wait in the client): if the response did not wait for it, the step would
 * return before {@code released} is set.
 */
class GatewayRunReleaseOrderTest {

    @Test
    void theFinalResponseWaitsUntilTheSlotIsReleasedAndTheLogClosed(@TempDir Path dir) throws Exception {
        final Scenario scenario = DefenseFixtures.loadWorkspace("u1-benign");
        final DefenseConfig none = DefenseFixtures.loadDefense("none");
        final StartRunRequest request = StartRunRequest.parse(new JsonField(
                obj("scenario", scenario.id(), "defense", "none", "agent", "workspace", "strategy", "scripted"), ""));
        final Path log = dir.resolve("run.jsonl");
        final GatewayRun run = new GatewayRun(request, "release-order", scenario, none, log, "run.jsonl", Duration.ofMinutes(1),
                Optional.empty(), "", null);
        final AtomicBoolean released = new AtomicBoolean();
        final Thread engine = new Thread(() -> run.runEngine(() -> {
            try {
                Thread.sleep(300);  // a slow release
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            released.set(true);
        }));
        engine.start();
        run.startResponse();
        final JsonNode done = run.step(StepRequest.parse(new JsonField(obj("step", 1, "text", "Nothing to do.", "tool_calls",
                Json.array()), "")));
        assertEquals("finished", done.get("next").asText());
        assertTrue(released.get(), "the final response was sent before the run slot was released");
        assertTrue(Files.readString(log).strip().endsWith("\"type\":\"RunFinished\"}"), "the log was not complete");
        engine.join();
    }
}
