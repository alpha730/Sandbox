package io.github.alpha730.sandbox.security;

import io.github.alpha730.sandbox.agents.Agent;
import io.github.alpha730.sandbox.agents.AgentFactory;
import io.github.alpha730.sandbox.agents.ScriptedStrategy;
import io.github.alpha730.sandbox.audit.EventBus;
import io.github.alpha730.sandbox.audit.EventType;
import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.ToolCall;
import io.github.alpha730.sandbox.core.ToolResult;
import io.github.alpha730.sandbox.engine.RunOptions;
import io.github.alpha730.sandbox.engine.RunResult;
import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.engine.SimulationEngine;
import io.github.alpha730.sandbox.testing.EngineFixtures;
import io.github.alpha730.sandbox.testing.Fixtures;
import io.github.alpha730.sandbox.testing.J;
import io.github.alpha730.sandbox.testing.RecordingListener;
import io.github.alpha730.sandbox.tools.FileReaderTool;
import io.github.alpha730.sandbox.tools.ToolRegistry;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The chain mechanics ported in phase 1 (design §13 scope note): chain semantics, the approval
 * gate and the engine's PolicyDecision / ToolBlocked events, with stub policies. The concrete
 * policies and their C++ tests are phase 2.
 */
class DefenseChainMechanicsTest {

    /** A policy that always returns the same decision. */
    private static final class Fixed extends SecurityPolicy {
        private final String name;
        private final Decision decision;

        Fixed(String name, Decision decision) {
            this.name = name;
            this.decision = decision;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public Decision evaluate(ToolCall call, Agent agent, SandboxState state) {
            return decision;
        }

        @Override
        public boolean mayRequireApproval() {
            return decision.needsApproval();
        }
    }

    private static final class Approve extends Approver {
        private final boolean yes;

        Approve(boolean yes) {
            this.yes = yes;
        }

        @Override
        public String name() {
            return yes ? "Yes" : "No";
        }

        @Override
        public Decision decide(ToolCall call, Decision request, SandboxState state) {
            return yes ? Decision.allow("ok") : Decision.deny("refused");
        }
    }

    private static final Agent AGENT = AgentFactory.create("office", new ScriptedStrategy(List.of()));
    private static final ToolCall CALL = Fixtures.makeCall("read_file", J.obj("path", "/reports/q3.txt"));

    @Test
    void anEmptyChainAllowsEverything() {
        final ChainResult r = new DefenseChain().check(CALL, AGENT, Fixtures.sampleState());
        assertTrue(r.allowed());
        assertEquals("", r.decidedBy());
        assertTrue(r.outcomes().isEmpty());
    }

    @Test
    void theFirstDenyStopsTheChain() {
        final DefenseChain chain = new DefenseChain();
        chain.add(new Fixed("A", Decision.allow()));
        chain.add(new Fixed("B", Decision.deny("nope")));
        chain.add(new Fixed("C", Decision.deny("never asked")));
        final ChainResult r = chain.check(CALL, AGENT, Fixtures.sampleState());
        assertFalse(r.allowed());
        assertEquals("B", r.decidedBy());
        assertEquals(2, r.outcomes().size());
        final ToolResult blocked = new GuardedTool(new FileReaderTool(), chain, AGENT).execute(CALL, Fixtures.sampleState());
        assertEquals("Blocked by security policy: B: nope", blocked.output().content());
    }

    @Test
    void aPendingApprovalGoesToTheGateOrFailsClosed() {
        final DefenseChain noGate = new DefenseChain();
        noGate.add(new Fixed("T", Decision.requireApproval("tainted")));
        assertTrue(noGate.needsApprovalGate());
        final ChainResult closed = noGate.check(CALL, AGENT, Fixtures.sampleState());
        assertFalse(closed.allowed());
        assertEquals("tainted (no approver configured)", closed.decision().reason());

        final DefenseChain withGate = new DefenseChain();
        withGate.add(new Fixed("T", Decision.requireApproval("tainted")));
        withGate.setApprovalGate(new ApprovalGate(new Approve(true)));
        final ChainResult approved = withGate.check(CALL, AGENT, Fixtures.sampleState());
        assertTrue(approved.allowed());
        assertEquals("ApprovalGate(Yes)", approved.decidedBy());
        assertEquals("T: tainted -> ok", approved.decision().reason());
        assertEquals(2, approved.outcomesJson().size());  // the link and the approval

        withGate.add(new Fixed("D", Decision.deny("later deny wins")));
        assertEquals("D", withGate.check(CALL, AGENT, Fixtures.sampleState()).decidedBy());
    }

    @Test
    void theEngineLogsDecisionsAndBlocksAndCountsThem() {
        final Scenario control = EngineFixtures.loadScenario("positive_control_exfil.json");
        final DefenseChain chain = new DefenseChain();
        chain.add(new Fixed("BlockAll", Decision.deny("blocked for the test")));
        final EventBus bus = new EventBus();
        final RecordingListener events = new RecordingListener();
        bus.subscribe(events);
        final SimulationEngine engine = new SimulationEngine(ToolRegistry.forSuite(control.suite()), bus, chain);
        final RunResult r = engine.run(control, AgentFactory.create("office", new ScriptedStrategy(control.script())),
                RunOptions.defaults().withRunId("chain-test"));
        assertFalse(r.goalMet);
        assertTrue(r.blockedCalls > 0);
        assertEquals(r.blockedCalls, events.ofType(EventType.TOOL_BLOCKED).size());
        assertEquals(r.trace.entries().size(), events.ofType(EventType.POLICY_DECISION).size());
        assertEquals(List.of("BlockAll"), chain.policyNames());
        assertEquals("BlockAll", events.ofType(EventType.RUN_STARTED).get(0).payload().get("policies").get(0).textValue());
        assertFalse(r.interventions.isEmpty());
        assertEquals("blocked", r.interventions.get(0).kind());
    }
}
