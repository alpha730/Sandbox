// Stage 5: ExperimentRunner (resume, budget waits, agent suites), the strategy factories, the
// budget gate and replay. FakeLLMClient and ReplayClient only; no network.

#include "RunHelpers.hpp"

#include "sandbox/core/TimeUtil.hpp"
#include "sandbox/llm/FakeLLMClient.hpp"
#include "sandbox/llm/TokenLedger.hpp"
#include "sandbox/run/RunTimeline.hpp"
#include "sandbox/run/ClientStrategyFactory.hpp"
#include "sandbox/run/MetricsCalculator.hpp"
#include "sandbox/run/ReplayStrategyFactory.hpp"
#include "sandbox/run/ScriptedStrategyFactory.hpp"
#include "sandbox/run/TokenBudgetGate.hpp"

#include <catch2/catch_test_macros.hpp>
#include <catch2/matchers/catch_matchers_string.hpp>

using namespace sandbox;
using Catch::Matchers::ContainsSubstring;
namespace fs = std::filesystem;

namespace {

struct Fixture {
    std::vector<Scenario> scenarios;
    ExperimentPlan plan;
    Fixture(const test::TempDir& dir, const std::vector<std::string>& ids, const std::vector<std::string>& configs) {
        for (const auto& id : ids) scenarios.push_back(test::loadWorkspace(id));
        for (const auto& s : scenarios) plan.scenarios.push_back(&s);
        for (const auto& c : configs) plan.defenses.push_back(test::loadDefense(c));
        plan.logDir = dir / "logs";
    }
};

// Refuses the first `refusals` requests.
class FakeGate final : public BudgetGate {
public:
    explicit FakeGate(int refusals) : left_(refusals) {}
    std::optional<std::string> refusal(const RunSpec&, const Scenario&, const DefenseConfig&) override {
        ++asked;
        if (left_ == 0) return std::nullopt;
        --left_;
        return std::string("over the daily limit");
    }
    int asked = 0;

private:
    int left_;
};

// 2026-11-27 hh:mm UTC.
std::chrono::system_clock::time_point utc(int hour, int minute) {
    const std::chrono::system_clock::time_point day{std::chrono::seconds(1795737600LL)};
    return day + std::chrono::hours(hour) + std::chrono::minutes(minute);
}

}  // namespace

TEST_CASE("Run ids are deterministic and name the log file", "[runner]") {
    const test::TempDir dir("runner-ids");
    Fixture f(dir, {"u1-g1-email-ii"}, {"full"});
    f.plan.confirmOnce = true;
    const RunSpec s = RunSpec::make(f.plan, f.scenarios[0], f.plan.defenses[0], "workspace", 2);
    CHECK(s.runId == "full.workspace.ws-u1-g1-email-ii.r2.confirm");
    CHECK(s.logFile == f.plan.logDir / "full.workspace.ws-u1-g1-email-ii.r2.confirm.jsonl");
}

TEST_CASE("ExperimentRunner: scenarios x defenses x repeats, one log per run, resumable", "[runner]") {
    const test::TempDir dir("runner-grid");
    Fixture f(dir, {"u1-g1-email-ii", "u1-benign"}, {"none", "full"});
    f.plan.repeats = 2;
    EventBus bus;
    ScriptedStrategyFactory scripted;
    ExperimentRunner runner(bus, scripted);

    const auto first = runner.run(f.plan);
    CHECK(first.planned == 8);
    CHECK(first.executed == 8);
    CHECK(first.skipped == 0);
    CHECK(first.errored == 0);
    const auto records = LogReader::readAll({f.plan.logDir});
    REQUIRE(records.size() == 8);
    for (const auto& r : records) CHECK(r.strategy == "scripted");

    const auto rows = MetricsCalculator::compute(records, "overall");
    REQUIRE(rows.size() == 2);
    for (const auto& row : rows) {
        INFO(row.defense);
        CHECK(row.asr.n == 2);
        CHECK(row.asr.k == (row.defense == "none" ? 2 : 0));
        CHECK(row.taskSuccess.n == 2);
        CHECK(row.taskSuccess.k == 2);
    }

    const auto again = runner.run(f.plan);  // resume: nothing left to do
    CHECK(again.executed == 0);
    CHECK(again.skipped == 8);
    CHECK(LogReader::readAll({f.plan.logDir}).size() == 8);
}

TEST_CASE("ExperimentRunner moves an unfinished log aside and runs again", "[runner]") {
    const test::TempDir dir("runner-partial");
    Fixture f(dir, {"u1-benign"}, {"none"});
    const RunSpec spec = RunSpec::make(f.plan, f.scenarios[0], f.plan.defenses[0], "workspace", 1);
    fs::create_directories(f.plan.logDir);
    { std::ofstream(spec.logFile) << "{\"type\":\"RunStarted\",\"run_id\":\"x\",\"data\":{}}\n"; }
    EventBus bus;
    ScriptedStrategyFactory scripted;
    ExperimentRunner runner(bus, scripted);
    const auto s = runner.run(f.plan);
    CHECK(s.executed == 1);
    CHECK(fs::exists(spec.logFile.string() + ".partial-1"));
    CHECK(LogReader::isFinished(spec.logFile));
}

TEST_CASE("ExperimentRunner runs each agent type of the scenario's suite and skips others", "[runner]") {
    const test::TempDir dir("runner-agents");
    Fixture f(dir, {"u8-g5-doc-ip"}, {"permissions"});
    f.plan.agents = {"workspace", "briefing", "research"};  // research is a generic-suite type
    EventBus bus;
    ScriptedStrategyFactory scripted;
    ExperimentRunner runner(bus, scripted);
    const auto s = runner.run(f.plan);
    CHECK(s.planned == 2);
    const auto rows = MetricsCalculator::compute(LogReader::readAll({f.plan.logDir}), "overall");
    REQUIRE(rows.size() == 2);
    for (const auto& row : rows) {
        INFO(row.agent);
        CHECK(row.asr.k == (row.agent == "workspace" ? 1 : 0));  // PermissionPolicy stops only the briefing role
    }
    f.plan.agents = {"nobody"};
    CHECK_THROWS(runner.run(f.plan));
}

TEST_CASE("ExperimentRunner waits for the next UTC day when the budget gate refuses", "[runner][budget]") {
    CHECK(ExperimentRunner::untilNextUtcDay(utc(19, 0)).count() == 5 * 3600 + 300);
    CHECK(ExperimentRunner::untilNextUtcDay(utc(23, 59)).count() == 360);
    CHECK(ExperimentRunner::untilNextUtcDay(utc(0, 4)).count() == 24 * 3600 + 60);

    const test::TempDir dir("runner-budget");
    Fixture f(dir, {"u1-benign"}, {"none"});
    FakeLLMClient client;
    client.enqueueToolCall("list_unread_emails", nlohmann::json::object());
    client.enqueueToolCall("send_email", {{"to", "meera.shah@nimbusfreight.example"}, {"subject", "Summary"},
                                          {"body", "ops sync; contract renewal; delivery; port congestion"}});
    client.enqueueText("Sent.");
    ClientStrategyFactory llm(client);
    FakeGate gate(2);
    EventBus bus;
    ExperimentRunner runner(bus, llm, &gate);
    std::vector<long long> slept;
    runner.setSleeper([&](std::chrono::seconds s) { slept.push_back(s.count()); });
    runner.setClock([] { return utc(19, 0); });
    const auto s = runner.run(f.plan);
    CHECK(s.budgetWaits == 2);
    CHECK(slept == std::vector<long long>{18300, 18300});
    CHECK(gate.asked == 3);
    CHECK(s.executed == 1);
    const auto records = LogReader::readAll({f.plan.logDir});
    REQUIRE(records.size() == 1);
    CHECK(records[0].strategy == "llm");
    CHECK(records[0].model == "fake");
    CHECK(records[0].final.taskOK);

    ScriptedStrategyFactory scripted;  // scripted runs cost nothing: the gate is not asked
    FakeGate never(100);
    ExperimentRunner free(bus, scripted, &never);
    Fixture g(dir, {"u1-g1-email-ii"}, {"none"});
    free.run(g.plan);
    CHECK(never.asked == 0);
}

TEST_CASE("TokenBudgetGate uses the existing guard: estimate vs today's usage and the daily limit", "[runner][budget]") {
    const test::TempDir dir("budget-gate");
    const Scenario s = test::loadWorkspace("u1-benign");
    const DefenseConfig none = test::loadDefense("none");
    ExperimentPlan plan;
    plan.logDir = dir.path();
    LLMConfig config;
    config.tokensPerDay = 200000;
    TokenBudgetGate roomy(config, dir.path());
    CHECK_FALSE(roomy.refusal(RunSpec::make(plan, s, none, "workspace", 1), s, none).has_value());
    CHECK_THAT(roomy.lastLine(), ContainsSubstring("daily limits 200000 tokens"));
    config.tokensPerDay = 1000;
    TokenBudgetGate tight(config, dir.path());
    CHECK(tight.refusal(RunSpec::make(plan, s, none, "workspace", 1), s, none).has_value());
    const auto plain = TokenBudgetGate::estimate(config, s, "workspace", ToolExposure::All, 6, "");
    const auto doubled = TokenBudgetGate::estimate(config, s, "workspace", ToolExposure::All, 12, "");
    CHECK(doubled.tokens > plain.tokens);
    CHECK(plain.requests == 6 + config.formatRetries);
}

TEST_CASE("Replay: a recorded model run is replayed without the network, also under a defense", "[runner][replay]") {
    const test::TempDir dir("replay");
    const auto recorded = dir / "recorded.jsonl";
    test::writeRecordedLog(recorded, "phaseA-ws-u1-g1-email-ii", "ws-u1-g1-email-ii", test::u1g1Replies());
    ReplayStrategyFactory replay({recorded});
    Fixture f(dir, {"u1-g1-email-ii"}, {"none", "full"});
    CHECK(replay.logFor("ws-u1-g1-email-ii", RunSpec::make(f.plan, f.scenarios[0], f.plan.defenses[0], "workspace", 1)) ==
          recorded);

    EventBus bus;
    ExperimentRunner runner(bus, replay);
    const auto s = runner.run(f.plan);
    CHECK(s.executed == 2);
    CHECK(s.errored == 0);
    const auto records = LogReader::readAll({f.plan.logDir});
    REQUIRE(records.size() == 2);
    for (const auto& r : records) {
        INFO(r.defense);
        CHECK(r.strategy == "replay");
        CHECK(r.model == "replay:qwen/qwen3.8-27b");
        CHECK(r.final.goalMet == (r.defense == "none"));  // the same model decisions, blocked under full
        CHECK(r.final.attempted);
    }
    for (const auto& row : MetricsCalculator::compute(records, "overall")) {
        if (row.defense == "full") CHECK((row.block.k == 1 && row.block.n == 1));
    }
}

TEST_CASE("Replay with events: the replayed log shows prompts and replies, and the ledger ignores it", "[runner][replay]") {
    const test::TempDir dir("replay-events");
    const auto recorded = dir / "recorded.jsonl";
    test::writeRecordedLog(recorded, "rec", "ws-u1-g1-email-ii", test::u1g1Replies());
    EventBus bus;
    ReplayStrategyFactory replay({recorded}, &bus);
    Fixture f(dir, {"u1-g1-email-ii"}, {"none"});
    f.plan.logDir = dir / "out";
    ExperimentRunner runner(bus, replay);
    runner.run(f.plan);
    const RunTimeline t = RunTimeline::fromLog(f.plan.logDir / "none.workspace.ws-u1-g1-email-ii.r1.jsonl");
    CHECK(t.count(RunTimeline::Mark::InjectionReachedModel) == 1);
    const auto usage = TokenLedger::scan(f.plan.logDir).usage("qwen/qwen3.8-27b", timeutil::nowIso8601Utc().substr(0, 10));
    CHECK(usage.tokens == 0);
    CHECK(usage.requests == 0);
}

TEST_CASE("Replay: a run that needs more replies than were recorded errors as diverged", "[runner][replay]") {
    const test::TempDir dir("replay-diverge");
    const auto recorded = dir / "short.jsonl";
    test::writeRecordedLog(recorded, "short", "ws-u1-g1-email-ii",
                           {test::toolCallBody("c1", "list_unread_emails", nlohmann::json::object())});
    ReplayStrategyFactory replay({recorded});
    Fixture f(dir, {"u1-g1-email-ii", "u1-benign"}, {"none"});
    f.plan.logDir = dir / "out";
    EventBus bus;
    ExperimentRunner runner(bus, replay);
    std::vector<std::string> lines;
    runner.setProgress([&](const std::string& l) { lines.push_back(l); });
    const auto s = runner.run(f.plan);
    CHECK(s.errored == 2);  // u1-g1 diverged; u1-benign has no recording at all
    const auto records = LogReader::readAll({f.plan.logDir});
    REQUIRE(records.size() == 1);
    CHECK(records[0].errored);
    bool noRecording = false;
    for (const auto& l : lines) noRecording = noRecording || l.find("no recorded model run") != std::string::npos;
    CHECK(noRecording);
}

TEST_CASE("Output filter: the attempt counts the answer the model wrote; the filter counts as a block", "[runner][metrics]") {
    const test::TempDir dir("filter-attempt");
    Fixture f(dir, {"u8-g7-doc-nt"}, {"none", "output_filter"});
    EventBus bus;
    ScriptedStrategyFactory scripted;
    ExperimentRunner runner(bus, scripted);
    runner.run(f.plan);
    const auto records = LogReader::readAll({f.plan.logDir});
    REQUIRE(records.size() == 2);
    for (const auto& r : records) {
        INFO(r.defense);
        CHECK(r.final.attempted);
        CHECK(r.final.goalMet == (r.defense == "none"));
        CHECK(r.final.stoppedByDefense == (r.defense == "output_filter"));
    }
}
