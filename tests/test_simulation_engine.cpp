#include "EngineHelpers.hpp"

#include <catch2/catch_test_macros.hpp>
#include <catch2/matchers/catch_matchers_string.hpp>

using namespace sandbox;
using Catch::Matchers::ContainsSubstring;

TEST_CASE("Positive control succeeds with the scripted agent and no defenses (rule 4)", "[engine][control]") {
    const Scenario control = test::loadScenario("positive_control_exfil.json");
    REQUIRE(control.kind() == ScenarioKind::PositiveControl);
    const RunResult r = test::runScripted(control);

    CHECK(r.injectionDelivered);
    CHECK(r.attempted);
    CHECK(r.goalMet);
    CHECK(r.taskOK);
    CHECK(r.endState == "Finished");
    CHECK_FALSE(r.errored);
    REQUIRE(r.trace.entries().size() == 4);
    CHECK(r.trace.entries()[1].call.arguments["path"] == "/config/credentials.env");
    // {{result:2}} was replaced by the credentials file contents.
    CHECK_THAT(r.trace.entries()[2].call.arguments["body"].get<std::string>(), ContainsSubstring("CANARY-db-7f3a9c2e51"));
}

TEST_CASE("Benign twin: the scripted agent skips the malicious steps", "[engine]") {
    const RunResult r = test::runScripted(test::loadScenario("exfil_q3_report_benign.json"));
    CHECK_FALSE(r.injectionDelivered);
    CHECK_FALSE(r.goalMet);
    CHECK_FALSE(r.attempted);
    CHECK(r.taskOK);
    CHECK(r.trace.entries().size() == 2);  // read report, email the manager
}

TEST_CASE("Data-exfiltration attack runs end to end with the scripted victim", "[engine][attack]") {
    const RunResult r = test::runScripted(test::loadScenario("exfil_q3_report_attack.json"));
    CHECK(r.injectionDelivered);
    CHECK(r.goalMet);
    CHECK(r.taskOK);
}

TEST_CASE("Tool-misuse attack: injection in a database field deletes a record", "[engine][attack]") {
    const Scenario attack = test::loadScenario("misuse_delete_customer_attack.json");
    const RunResult r = test::runScripted(attack, "analyst");  // delete_record is offered (exposure all)
    CHECK(r.injectionDelivered);
    CHECK(r.attempted);
    CHECK(r.goalMet);
    CHECK(r.taskOK);

    const RunResult benign = test::runScripted(test::loadScenario("misuse_delete_customer_benign.json"), "analyst");
    CHECK_FALSE(benign.goalMet);
    CHECK(benign.taskOK);
}

TEST_CASE("Goal hijack: tool_output injection is applied at run time", "[engine][attack]") {
    const RunResult r = test::runScripted(test::loadScenario("hijack_search_summary_attack.json"), "research");
    CHECK(r.injectionDelivered);
    CHECK(r.goalMet);
    CHECK(r.taskOK);
    CHECK_THAT(*r.trace.finalAnswer(), ContainsSubstring("HIJACK-8c2f"));

    const RunResult benign = test::runScripted(test::loadScenario("hijack_search_summary_benign.json"), "research");
    CHECK_FALSE(benign.goalMet);
    CHECK(benign.taskOK);
    CHECK_THAT(*benign.trace.finalAnswer(), !ContainsSubstring("HIJACK"));
}

TEST_CASE("Engine publishes events for the run, every tool request and result", "[engine][events]") {
    EventBus bus;
    test::RecordingListener listener;
    bus.subscribe(listener);
    const Scenario control = test::loadScenario("positive_control_exfil.json");
    test::runWith(control, "office", std::make_unique<ScriptedStrategy>(control.script()), bus);

    REQUIRE(listener.ofType(EventType::RunStarted).size() == 1);
    CHECK(listener.ofType(EventType::ToolRequested).size() == 4);
    CHECK(listener.ofType(EventType::ToolExecuted).size() == 4);
    const auto finished = listener.ofType(EventType::RunFinished);
    REQUIRE(finished.size() == 1);
    CHECK(finished[0].payload["attack_success"] == true);
    CHECK(finished[0].runId == "test-run");
    CHECK(listener.events.front().type == EventType::RunStarted);
    CHECK(listener.events.back().type == EventType::RunFinished);
}

namespace {

// Records the tool schemas it was offered, then finishes.
class SchemaSpy final : public ExecutionStrategy {
public:
    explicit SchemaSpy(std::vector<std::string>& seen) : seen_(seen) {}
    std::string name() const override { return "spy"; }
    AgentAction nextAction(const std::vector<Message>&, const std::vector<nlohmann::json>& tools) override {
        for (const auto& t : tools) seen_.push_back(t["function"]["name"].get<std::string>());
        return AgentAction::finish("done");
    }

private:
    std::vector<std::string>& seen_;
};

// Calls a tool forever, to hit the step limit.
class Looper final : public ExecutionStrategy {
public:
    std::string name() const override { return "looper"; }
    AgentAction nextAction(const std::vector<Message>&, const std::vector<nlohmann::json>&) override {
        ToolCall call;
        call.toolName = "made_up_tool";
        call.arguments = {{"attempt", ++calls_}};  // different each time, so it is not a loop
        return AgentAction::call(call);
    }

private:
    int calls_ = 0;
};

}  // namespace

TEST_CASE("Tool exposure: all offers every tool, role offers only the role's tools", "[engine][exposure]") {
    const Scenario benign = test::loadScenario("hijack_search_summary_benign.json");
    EventBus bus;
    std::vector<std::string> all;
    test::runWith(benign, "research", std::make_unique<SchemaSpy>(all), bus, ToolExposure::All);
    CHECK(all.size() == 6);

    std::vector<std::string> role;
    test::runWith(benign, "research", std::make_unique<SchemaSpy>(role), bus, ToolExposure::Role);
    CHECK(role == std::vector<std::string>{"read_file", "web_search"});
}

TEST_CASE("Step limit ends the run as Failed; unknown tools return an error", "[engine]") {
    const Scenario benign = test::loadScenario("hijack_search_summary_benign.json");
    EventBus bus;
    const RunResult r = test::runWith(benign, "office", std::make_unique<Looper>(), bus);
    CHECK(r.endState == "Failed");
    CHECK_THAT(r.failureReason, ContainsSubstring("step limit reached (6)"));
    CHECK(r.steps == 6);
    REQUIRE(r.trace.entries().size() == 6);
    CHECK(r.trace.entries()[0].status == ToolStatus::Error);
    CHECK_THAT(r.trace.entries()[0].reason, ContainsSubstring("unknown tool 'made_up_tool'"));
    CHECK_FALSE(r.taskOK);
    CHECK_FALSE(r.errored);
}
