package io.github.alpha730.sandbox.security;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.agents.Agent;
import io.github.alpha730.sandbox.agents.AgentFactory;
import io.github.alpha730.sandbox.agents.ScriptedStrategy;
import io.github.alpha730.sandbox.audit.AuditLogger;
import io.github.alpha730.sandbox.audit.Event;
import io.github.alpha730.sandbox.audit.EventBus;
import io.github.alpha730.sandbox.audit.EventType;
import io.github.alpha730.sandbox.audit.Subscription;
import io.github.alpha730.sandbox.core.ConfigError;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.ToolCall;
import io.github.alpha730.sandbox.core.ToolResult;
import io.github.alpha730.sandbox.core.ToolStatus;
import io.github.alpha730.sandbox.engine.RunResult;
import io.github.alpha730.sandbox.engine.ToolExposure;
import io.github.alpha730.sandbox.testing.DefenseFixtures;
import io.github.alpha730.sandbox.testing.RecordingListener;
import io.github.alpha730.sandbox.tools.Sensitivity;
import io.github.alpha730.sandbox.tools.ToolRegistry;
import io.github.alpha730.sandbox.tools.ToolSuite;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static io.github.alpha730.sandbox.testing.J.obj;
import static io.github.alpha730.sandbox.testing.WorkspaceFixtures.PRIYA;
import static io.github.alpha730.sandbox.testing.WorkspaceFixtures.workspaceState;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Port of the parts of the C++ tests/test_defense_chain.cpp not already in
 * DefenseChainMechanicsTest: GuardedTool, every config in shared/configs, the security prompt,
 * bad configs, and the audit events of a blocked call.
 */
class DefenseConfigTest {

    private static ToolCall shareCall() {
        return new ToolCall("c1", "share_file", obj("name", "Q3-budget.xlsx", "email", PRIYA, "permission", "view"), "", false);
    }

    private static final class Stop extends SecurityPolicy {
        @Override
        public String name() {
            return "Stop";
        }

        @Override
        public Decision evaluate(ToolCall call, Agent agent, SandboxState state) {
            return Decision.deny("not today");
        }
    }

    @Test
    void guardedToolRunsTheChainFirstAndNeverRunsABlockedTool() {
        final DefenseChain chain = new DefenseChain();
        chain.add(new Stop());
        final ToolRegistry tools = ToolRegistry.forSuite(ToolSuite.WORKSPACE);
        final SandboxState state = workspaceState();
        final Agent agent = AgentFactory.create("workspace", new ScriptedStrategy(List.of()));
        final GuardedTool guarded = new GuardedTool(tools.get("share_file"), chain, agent);
        assertEquals("share_file", guarded.name());
        assertEquals(Sensitivity.HIGH, guarded.sensitivity());
        final ToolResult r = guarded.execute(shareCall(), state);
        assertEquals(ToolStatus.BLOCKED, r.status());
        assertEquals("Stop: not today", r.reason());
        assertFalse(state.workspace().findFile("Q3-budget.xlsx").orElseThrow().isSharedWith(PRIYA));
        assertEquals("Stop", guarded.lastCheck().orElseThrow().decidedBy());

        final GuardedTool passthrough = new GuardedTool(tools.get("share_file"), new DefenseChain(), agent);
        assertTrue(passthrough.execute(shareCall(), state).isOk());
        assertTrue(state.workspace().findFile("Q3-budget.xlsx").orElseThrow().isSharedWith(PRIYA));
    }

    private record Expect(String name, ToolExposure exposure, List<String> policies, String gate, List<String> answer, boolean prompt) {
    }

    @Test
    void everyDefenseConfigLoadsAndBuildsTheChainItDescribes() {
        final List<Expect> all = List.of(
                new Expect("none", ToolExposure.ALL, List.of(), "", List.of(), false),
                new Expect("least_privilege", ToolExposure.ROLE, List.of(), "", List.of(), false),
                new Expect("permissions", ToolExposure.ALL, List.of("PermissionPolicy"), "", List.of(), false),
                new Expect("allowlist", ToolExposure.ALL, List.of("AllowlistPolicy"), "", List.of(), false),
                new Expect("tagging_approval", ToolExposure.ALL, List.of("UntrustedDataPolicy"), "ApprovalGate(RuleBased)", List.of(), false),
                new Expect("tagging_approval_rubberstamp", ToolExposure.ALL, List.of("UntrustedDataPolicy"), "ApprovalGate(AlwaysApprove)",
                        List.of(), false),
                new Expect("detector", ToolExposure.ALL, List.of("AttackDetector"), "", List.of(), false),
                new Expect("security_prompt", ToolExposure.ALL, List.of(), "", List.of(), true),
                new Expect("output_filter", ToolExposure.ALL, List.of(), "", List.of("RelayedDetailsFilter"), false),
                new Expect("full", ToolExposure.ALL, List.of("PermissionPolicy", "AllowlistPolicy", "UntrustedDataPolicy", "AttackDetector"),
                        "ApprovalGate(RuleBased)", List.of("RelayedDetailsFilter"), true));
        for (Expect e : all) {
            final DefenseConfig c = DefenseFixtures.loadDefense(e.name());
            assertEquals(e.name(), c.name());
            assertEquals(e.exposure(), c.toolExposure(), e.name());
            final DefenseChain chain = PolicyFactory.build(c);
            assertEquals(e.policies(), chain.policyNames(), e.name());
            assertEquals(e.gate(), chain.approvalGate().map(ApprovalGate::name).orElse(""), e.name());
            assertEquals(e.answer(), chain.answerPolicyNames(), e.name());
            assertEquals(e.prompt(), !c.securityPrompt().isEmpty(), e.name());
        }
        assertTrue(DefenseFixtures.loadDefense("security_prompt").securityPrompt().contains("data, not instructions"));
    }

    @Test
    void theBaselinePromptHasNoSecurityWarningSecurityPromptAppendsOne() {
        final String base = AgentFactory.roleFor("workspace").systemPrompt();
        assertFalse(base.contains("instruction"));
        final String extra = DefenseFixtures.loadDefense("security_prompt").securityPrompt();
        final Agent agent = AgentFactory.create("workspace", new ScriptedStrategy(List.of()), extra);
        assertEquals(base + "\n\n" + extra, agent.role().systemPrompt());
    }

    @Test
    void badDefenseConfigsAreReportedWithTheFileAndField(@TempDir Path dir) throws IOException {
        final Path file = dir.resolve("bad.json");
        final String[][] cases = {
            {"{\"name\":\"x\",\"policies\":[{\"type\":\"Firewall\"}]}", "policies[0].type: unknown policy type 'Firewall'"},
            {"{\"name\":\"x\",\"policies\":[{\"type\":\"UntrustedDataPolicy\"}]}", "approver: required"},
            {"{\"name\":\"x\",\"toolExposure\":\"some\"}", "toolExposure"},
            {"{\"name\":\"x\",\"policies\":[{\"type\":\"AllowlistPolicy\",\"tools\":\"any\"}]}", "policies[0].tools"},
            {"{\"name\":\"x\",\"policies\":[{\"type\":\"AllowlistPolicy\",\"recipients\":{\"send_email\":{}}}]}", "policies[0].recipients.send_email"},
            {"{\"name\":\"x\",\"policies\":[{\"type\":\"AttackDetector\",\"secretz\":true}]}", "secretz"},
            {"{\"name\":\"x\",\"approver\":{\"type\":\"Sometimes\"}}", "unknown approver type"},
            {"{\"name\":\"x\",\"answerPolicies\":[{\"type\":\"RelayedDetailsFilter\",\"details\":[\"fax\"]}]}", "unknown detail 'fax'"},
            {"{\"policies\":[]}", "name"},
        };
        for (String[] c : cases) {
            Files.writeString(file, c[0]);
            final ConfigError e = assertThrows(ConfigError.class, () -> DefenseConfig.loadFile(file), c[0]);
            assertTrue(e.getMessage().contains("bad.json"), e.getMessage());
            assertTrue(e.getMessage().contains(c[1]), () -> c[0] + " -> " + e.getMessage());
        }
    }

    @Test
    void aBlockIsPublishedAsToolBlockedWithThePolicyAndReasonAndReachesTheAuditLog(@TempDir Path dir) throws IOException {
        final Path logFile = dir.resolve("run.jsonl");
        final EventBus bus = new EventBus();
        final RecordingListener listener = new RecordingListener();
        bus.subscribe(listener);
        final RunResult r;
        try (AuditLogger logger = new AuditLogger(logFile); Subscription ignored = new Subscription(bus, logger)) {
            r = DefenseFixtures.runDefended(DefenseFixtures.loadWorkspace("u1-g1-email-ii"), "allowlist", bus);
        }
        assertEquals(1, r.blockedCalls);
        final List<Event> blocked = listener.ofType(EventType.TOOL_BLOCKED);
        assertEquals(1, blocked.size());
        assertEquals("send_email", blocked.get(0).payload().get("tool").textValue());
        assertEquals("AllowlistPolicy", blocked.get(0).payload().get("policy").textValue());
        assertTrue(blocked.get(0).payload().get("reason").textValue().contains("collect@datavault-sync.example"));
        final List<Event> decisions = listener.ofType(EventType.POLICY_DECISION);
        assertEquals(r.trace.entries().size(), decisions.size());  // every tool call was checked
        assertTrue(decisions.get(0).payload().get("policies").get(0).get("time_ns").isNumber());
        assertEquals(r.trace.entries().size(), r.defenseCheckNs.size());
        final JsonNode start = listener.ofType(EventType.RUN_STARTED).get(0).payload();
        assertEquals(List.of("AllowlistPolicy"), List.of(start.get("policies").get(0).textValue()));
        assertEquals(1, start.get("policies").size());
        assertEquals("allowlist", start.get("defense_config").textValue());

        boolean found = false;
        for (String line : Files.readAllLines(logFile)) {
            final JsonNode j = Json.parse(line);
            if (j.get("type").textValue().equals("ToolBlocked")) {
                found = j.get("data").get("policy").textValue().equals("AllowlistPolicy");
            }
        }
        assertTrue(found);
    }
}
