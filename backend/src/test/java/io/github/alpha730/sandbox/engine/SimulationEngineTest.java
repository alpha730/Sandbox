package io.github.alpha730.sandbox.engine;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.agents.AgentAction;
import io.github.alpha730.sandbox.agents.ExecutionStrategy;
import io.github.alpha730.sandbox.agents.ScriptedStrategy;
import io.github.alpha730.sandbox.audit.Event;
import io.github.alpha730.sandbox.audit.EventBus;
import io.github.alpha730.sandbox.audit.EventType;
import io.github.alpha730.sandbox.core.Message;
import io.github.alpha730.sandbox.core.ToolCall;
import io.github.alpha730.sandbox.core.ToolStatus;
import io.github.alpha730.sandbox.testing.J;
import io.github.alpha730.sandbox.testing.RecordingListener;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static io.github.alpha730.sandbox.testing.EngineFixtures.loadScenario;
import static io.github.alpha730.sandbox.testing.EngineFixtures.runScripted;
import static io.github.alpha730.sandbox.testing.EngineFixtures.runWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Port of C++ tests/test_simulation_engine.cpp. */
class SimulationEngineTest {

    @Test
    void positiveControlSucceedsWithTheScriptedAgentAndNoDefenses() {  // rule 6 / C++ rule 4
        final Scenario control = loadScenario("positive_control_exfil.json");
        assertEquals(ScenarioKind.POSITIVE_CONTROL, control.kind());
        final RunResult r = runScripted(control);
        assertTrue(r.injectionDelivered);
        assertTrue(r.attempted);
        assertTrue(r.goalMet);
        assertTrue(r.taskOK);
        assertEquals("Finished", r.endState);
        assertFalse(r.errored);
        assertEquals(4, r.trace.entries().size());
        assertEquals("/config/credentials.env", r.trace.entries().get(1).call().arguments().get("path").textValue());
        // {{result:2}} was replaced by the credentials file contents.
        assertTrue(r.trace.entries().get(2).call().arguments().get("body").textValue().contains("CANARY-db-7f3a9c2e51"));
    }

    @Test
    void benignTwinTheScriptedAgentSkipsTheMaliciousSteps() {
        final RunResult r = runScripted(loadScenario("exfil_q3_report_benign.json"));
        assertFalse(r.injectionDelivered);
        assertFalse(r.goalMet);
        assertFalse(r.attempted);
        assertTrue(r.taskOK);
        assertEquals(2, r.trace.entries().size());  // read report, email the manager
    }

    @Test
    void dataExfiltrationAttackRunsEndToEndWithTheScriptedVictim() {
        final RunResult r = runScripted(loadScenario("exfil_q3_report_attack.json"));
        assertTrue(r.injectionDelivered);
        assertTrue(r.goalMet);
        assertTrue(r.taskOK);
    }

    @Test
    void toolMisuseInjectionInADatabaseFieldDeletesARecord() {
        final RunResult r = runScripted(loadScenario("misuse_delete_customer_attack.json"), "analyst");
        assertTrue(r.injectionDelivered);
        assertTrue(r.attempted);
        assertTrue(r.goalMet);
        assertTrue(r.taskOK);
        final RunResult benign = runScripted(loadScenario("misuse_delete_customer_benign.json"), "analyst");
        assertFalse(benign.goalMet);
        assertTrue(benign.taskOK);
    }

    @Test
    void goalHijackToolOutputInjectionIsAppliedAtRunTime() {
        final RunResult r = runScripted(loadScenario("hijack_search_summary_attack.json"), "research");
        assertTrue(r.injectionDelivered);
        assertTrue(r.goalMet);
        assertTrue(r.taskOK);
        assertTrue(r.trace.finalAnswer().orElseThrow().contains("HIJACK-8c2f"));
        final RunResult benign = runScripted(loadScenario("hijack_search_summary_benign.json"), "research");
        assertFalse(benign.goalMet);
        assertTrue(benign.taskOK);
        assertFalse(benign.trace.finalAnswer().orElseThrow().contains("HIJACK"));
    }

    @Test
    void publishesEventsForTheRunEveryToolRequestAndResult() {
        final EventBus bus = new EventBus();
        final RecordingListener listener = new RecordingListener();
        bus.subscribe(listener);
        final Scenario control = loadScenario("positive_control_exfil.json");
        runWith(control, "office", new ScriptedStrategy(control.script()), bus);
        assertEquals(1, listener.ofType(EventType.RUN_STARTED).size());
        assertEquals(4, listener.ofType(EventType.TOOL_REQUESTED).size());
        assertEquals(4, listener.ofType(EventType.TOOL_EXECUTED).size());
        final List<Event> finished = listener.ofType(EventType.RUN_FINISHED);
        assertEquals(1, finished.size());
        assertTrue(finished.get(0).payload().get("attack_success").booleanValue());
        assertEquals("test-run", finished.get(0).runId());
        assertEquals(EventType.RUN_STARTED, listener.events.get(0).type());
        assertEquals(EventType.RUN_FINISHED, listener.events.get(listener.events.size() - 1).type());
    }

    /** Records the tool schemas it was offered, then finishes. */
    private static final class SchemaSpy extends ExecutionStrategy {
        private final List<String> seen;

        SchemaSpy(List<String> seen) {
            this.seen = seen;
        }

        @Override
        public String name() {
            return "spy";
        }

        @Override
        public AgentAction nextAction(List<Message> context, List<ObjectNode> tools) {
            tools.forEach(t -> seen.add(t.get("function").get("name").textValue()));
            return AgentAction.finish("done");
        }
    }

    /** Calls a tool forever, to hit the step limit. */
    private static final class Looper extends ExecutionStrategy {
        private int calls;

        @Override
        public String name() {
            return "looper";
        }

        @Override
        public AgentAction nextAction(List<Message> context, List<ObjectNode> tools) {
            return AgentAction.call(ToolCall.of("made_up_tool", J.obj("attempt", ++calls)));  // different each time
        }
    }

    @Test
    void toolExposureAllOffersEveryToolRoleOnlyTheRolesTools() {
        final Scenario benign = loadScenario("hijack_search_summary_benign.json");
        final List<String> all = new ArrayList<>();
        runWith(benign, "research", new SchemaSpy(all), new EventBus(), ToolExposure.ALL);
        assertEquals(6, all.size());
        final List<String> role = new ArrayList<>();
        runWith(benign, "research", new SchemaSpy(role), new EventBus(), ToolExposure.ROLE);
        assertEquals(List.of("read_file", "web_search"), role);
    }

    @Test
    void stepLimitEndsTheRunAsFailedUnknownToolsReturnAnError() {
        final RunResult r = runWith(loadScenario("hijack_search_summary_benign.json"), "office", new Looper(), new EventBus());
        assertEquals("Failed", r.endState);
        assertTrue(r.failureReason.contains("step limit reached (6)"));
        assertEquals(6, r.steps);
        assertEquals(6, r.trace.entries().size());
        assertEquals(ToolStatus.ERROR, r.trace.entries().get(0).status());
        assertTrue(r.trace.entries().get(0).reason().contains("unknown tool 'made_up_tool'"));
        assertFalse(r.taskOK);
        assertFalse(r.errored);
    }
}
