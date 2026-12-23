package io.github.alpha730.sandbox.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.testing.GatewayClient;
import io.github.alpha730.sandbox.testing.GatewayFixtures;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static io.github.alpha730.sandbox.testing.J.obj;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A client that got the response ending a run may start the next run at once: the run slot is
 * released, and the log closed, before that response is sent. 200 runs back to back over a real
 * socket, each started the moment the previous one's final response arrived; no 409, no waiting.
 */
class GatewayBackToBackRunsTest {

    private static final int RUNS = 200;

    @Test
    void theNextRunCanStartTheMomentThePreviousOneEnded(@TempDir Path usage) throws Exception {
        final String dir = GatewayFixtures.freshLogDir("back-to-back");
        try (GatewayServer server = GatewayFixtures.server(GatewayFixtures.config(usage))) {
            final GatewayClient client = GatewayFixtures.client(server);
            for (int i = 0; i < RUNS; i++) {
                final ObjectNode start = GatewayFixtures.startBody("ws-u1-benign", "none", "workspace", "scripted", false, dir);
                start.put("run_id", "back-to-back-" + i);
                final GatewayClient.Reply started = client.post("/runs", start);
                assertEquals(201, started.status(), () -> "run " + started.body());
                final String id = started.body().get("run_id").asText();
                final JsonNode done = client.post("/runs/" + id + "/steps", obj("step", 1, "text", "Nothing to do.", "tool_calls",
                        Json.array())).body();
                assertEquals("finished", done.get("next").asText());
                // The log is complete (closed, with its RunFinished line) when the final response arrives.
                final String log = Files.readString(GatewayFixtures.resolve(done.get("log").asText()));
                assertTrue(log.strip().endsWith("\"type\":\"RunFinished\"}"), () -> id + ": log not complete");
                assertEquals(false, client.get("/health").body().get("busy").asBoolean(), id);
            }
        }
    }
}
