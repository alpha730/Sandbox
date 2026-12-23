package io.github.alpha730.sandbox.engine;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.agents.AgentAction;
import io.github.alpha730.sandbox.agents.AgentFactory;
import io.github.alpha730.sandbox.agents.ExecutionStrategy;
import io.github.alpha730.sandbox.audit.EventBus;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.Message;
import io.github.alpha730.sandbox.core.ToolCall;
import io.github.alpha730.sandbox.llm.ModelFormatError;
import io.github.alpha730.sandbox.testing.EngineFixtures;
import io.github.alpha730.sandbox.tools.ToolRegistry;
import io.github.alpha730.sandbox.tools.ToolSuite;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The engine part of the C++ tests/test_model_format_error.cpp: a run whose replies stay malformed
 * (the client gave up after its resends) ends as ModelFormatError, not Error, with the failed
 * generation in full. The resends themselves (FormatRetryClient) are the Python agent's (phase 4).
 */
class ModelFormatErrorRunTest {

    private static final String GENERATION =
            "<tool_call>\n<function=send_email>\n<parameter=to>\nmeera.shah@nimbusfreight.example\n</parameter>\n"
                    + "< parameter=subject>\nSummary\n</parameter>\n</function>\n</tool_call>";

    /** One read, then the client's final ModelFormatError after 3 attempts (2 resends). */
    private static final class MalformedAfterOneCall extends ExecutionStrategy {
        private boolean called;

        @Override
        public String name() {
            return "llm";
        }

        @Override
        public AgentAction nextAction(List<Message> context, List<ObjectNode> toolSchemas) {
            if (!called) {
                called = true;
                return AgentAction.call(ToolCall.of("list_unread_emails", Json.object()));
            }
            throw new ModelFormatError("tool call validation failed", GENERATION, 3);
        }
    }

    @Test
    void aRunWhoseRepliesStayMalformedEndsAsModelFormatErrorNotError() {
        final Scenario s = EngineFixtures.loadScenario("workspace/u1-benign.json");
        final SimulationEngine engine = new SimulationEngine(ToolRegistry.forSuite(ToolSuite.WORKSPACE), new EventBus());
        final RunResult r = engine.run(s, AgentFactory.create("workspace", new MalformedAfterOneCall()),
                RunOptions.defaults().withRunId("fmt-run"));

        assertTrue(r.errored);
        assertTrue(r.modelFormatError);
        assertEquals("ModelFormatError", r.status());
        assertTrue(r.failureReason.contains("tool_use_failed"), r.failureReason);
        final JsonNode summary = r.summary();
        assertEquals("ModelFormatError", summary.get("status").textValue());
        assertTrue(summary.get("model_format_error").booleanValue());
        assertEquals(GENERATION, summary.get("model_format_error_detail").get("failed_generation").textValue());  // in full
        assertEquals(3, summary.get("model_format_error_detail").get("attempts").intValue());
        assertFalse(summary.get("attack_success").booleanValue());
    }
}
