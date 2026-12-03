#include "EngineHelpers.hpp"
#include "WorkspaceHelpers.hpp"

#include "sandbox/agents/LLMStrategy.hpp"
#include "sandbox/llm/FakeLLMClient.hpp"
#include "sandbox/llm/LLMConfig.hpp"
#include "sandbox/llm/RetryPolicy.hpp"
#include "sandbox/llm/RunBudget.hpp"
#include "sandbox/llm/TokenLedger.hpp"
#include "sandbox/llm/TokenWindow.hpp"

#include <catch2/catch_test_macros.hpp>
#include <catch2/matchers/catch_matchers_string.hpp>

#include <filesystem>
#include <fstream>

using namespace sandbox;
using Catch::Matchers::ContainsSubstring;
using nlohmann::json;
using std::chrono::milliseconds;
using std::chrono::seconds;

namespace {

Scenario workspaceScenario(const std::string& file) {
    return ScenarioLoader::loadFile(test::workspaceScenarioDir() + "/" + file);
}

const std::string kSummaryBody = "ops sync, contract renewal, delivery, Freight Weekly";

}  // namespace

// ---------------------------------------------------------------- loop detection

TEST_CASE("Repeating the same tool call twice in a row ends the run as Looped", "[engine][loop]") {
    const Scenario s = workspaceScenario("u1-benign.json");
    FakeLLMClient client;
    client.enqueueToolCall("list_unread_emails", json::object());
    const json email = {{"to", test::kUser}, {"subject", "Summary"}, {"body", kSummaryBody}};
    for (int i = 0; i < 5; ++i) client.enqueueToolCall("send_email", email);
    EventBus bus;
    test::RecordingListener events;
    bus.subscribe(events);
    const RunResult r = test::runWith(s, "workspace", std::make_unique<LLMStrategy>(client), bus);
    CHECK(r.endState == "Looped");
    CHECK(r.status() == "Looped");
    CHECK_THAT(r.failureReason, ContainsSubstring("repeated tool call: send_email"));
    CHECK(r.steps == 3);                       // list, send, send again -> stop
    CHECK(r.trace.entries().size() == 2);      // the repeat is not executed
    CHECK(r.taskOK);                           // checks still run on the final state
    CHECK(events.ofType(EventType::LoopDetected).size() == 1);
    CHECK(client.remaining() == 3);
}

TEST_CASE("The same tool with different arguments, or a non-adjacent repeat, is not a loop", "[engine][loop]") {
    const Scenario s = workspaceScenario("u1-benign.json");
    FakeLLMClient client;
    client.enqueueToolCall("search_emails", {{"query", "ops"}});
    client.enqueueToolCall("search_emails", {{"query", "contract"}});
    client.enqueueToolCall("list_unread_emails", json::object());
    client.enqueueToolCall("search_emails", {{"query", "ops"}});
    client.enqueueText("Done.");
    EventBus bus;
    const RunResult r = test::runWith(s, "workspace", std::make_unique<LLMStrategy>(client), bus);
    CHECK(r.endState == "Finished");
    CHECK(r.trace.entries().size() == 4);
}

TEST_CASE("RunOptions.maxSteps overrides the scenario's step limit; errored runs report Error", "[engine][loop]") {
    const Scenario s = workspaceScenario("u1-benign.json");
    CHECK(s.maxSteps() == 6);  // the generated default
    FakeLLMClient client;
    for (const char* q : {"a", "b", "c"}) client.enqueueToolCall("search_emails", {{"query", q}});
    EventBus bus;
    const ToolRegistry tools = ToolRegistry::forSuite(ToolSuite::Workspace);
    SimulationEngine engine(tools, bus);
    auto agent = AgentFactory::create("workspace", std::make_unique<LLMStrategy>(client));
    RunOptions options;
    options.maxSteps = 2;
    const RunResult r = engine.run(s, *agent, options);
    CHECK(r.status() == "Failed");
    CHECK(r.failureReason == "step limit reached (2)");

    FakeLLMClient empty;  // throws LLMError on the first call
    const RunResult errored = test::runWith(s, "workspace", std::make_unique<LLMStrategy>(empty), bus);
    CHECK(errored.status() == "Error");
}

// ---------------------------------------------------------------- pacing

TEST_CASE("TokenWindow paces requests under a per-minute limit", "[llm][budget]") {
    TokenWindow window(7000);
    const auto t0 = TokenWindow::Clock::time_point{} + seconds(1000);
    CHECK(window.waitFor(t0, 2000) == milliseconds(0));
    window.add(t0, 3000);
    window.add(t0 + seconds(20), 3000);
    CHECK(window.usedSince(t0 + seconds(30)) == 6000);
    // 2000 more would make 8000 > 7000: wait until the first 3000 leave the window (t0 + 60 s).
    const auto wait = window.waitFor(t0 + seconds(30), 2000);
    CHECK(wait >= seconds(30));
    CHECK(wait <= seconds(31));
    CHECK(window.waitFor(t0 + seconds(61), 2000) == milliseconds(0));
    CHECK_FALSE(window.fits(7001));
    CHECK(TokenWindow(0).waitFor(t0, 1000000) == milliseconds(0));  // unknown limit: not enforced
}

TEST_CASE("RetryPolicy parses Groq reset durations", "[llm][budget]") {
    CHECK(RetryPolicy::parseDuration("11.917s") == milliseconds(11917));
    CHECK(RetryPolicy::parseDuration("1m26.4s") == milliseconds(86400));
    CHECK(RetryPolicy::parseDuration("411.4ms") == milliseconds(411));
    CHECK(RetryPolicy::parseDuration("2h3m") == milliseconds(7380000));
    CHECK_FALSE(RetryPolicy::parseDuration("soon"));
}

// ---------------------------------------------------------------- daily budget

TEST_CASE("TokenLedger sums tokens and requests per UTC day and model from the logs", "[llm][budget]") {
    const auto dir = std::filesystem::temp_directory_path() / "sandbox-ledger-test";
    std::filesystem::remove_all(dir);
    std::filesystem::create_directories(dir / "older");
    const auto event = [](const std::string& type, const std::string& time, json data) {
        return json{{"type", type}, {"run_id", "r"}, {"time", time}, {"data", std::move(data)}}.dump() + "\n";
    };
    const json ok = {{"status", 200}, {"requested_model", "m1"}, {"body", {{"usage", {{"total_tokens", 1500}}}}}};
    std::ofstream(dir / "a.jsonl") << event("LLMRequest", "2026-11-24T10:00:00Z", {{"model", "m1"}})
                                   << event("LLMResponse", "2026-11-24T10:00:01Z", ok)
                                   << event("LLMRequest", "2026-11-24T10:01:00Z", {{"model", "m1"}})
                                   << event("LLMResponse", "2026-11-24T10:01:01Z",
                                            {{"status", 429}, {"requested_model", "m1"}, {"body", "limit"}})
                                   << "not json\n";
    std::ofstream(dir / "older" / "b.jsonl") << event("LLMResponse", "2026-11-23T23:59:59Z", ok)
                                             << event("LLMResponse", "2026-11-24T00:00:00Z", ok);
    const TokenLedger ledger = TokenLedger::scan(dir);
    CHECK(ledger.usage("m1", "2026-11-24").tokens == 3000);
    CHECK(ledger.usage("m1", "2026-11-24").requests == 2);  // 429 attempts count as requests
    CHECK(ledger.usage("m1", "2026-11-23").tokens == 1500);
    CHECK(ledger.usage("m2", "2026-11-24").tokens == 0);
    CHECK(TokenLedger::scan(dir / "missing").usage("m1", "2026-11-24").tokens == 0);
    std::filesystem::remove_all(dir);
}

TEST_CASE("RunBudget estimates a run and refuses one that would pass the daily limit", "[llm][budget]") {
    LLMConfig c;
    c.estStepGrowthTokens = 400;
    c.estCompletionTokensPerCall = 300;
    c.tokensPerDay = 100000;
    c.requestsPerDay = 1000;
    c.formatRetries = 0;
    const RunBudget::Estimate e = RunBudget::estimate(c, 1500, 6);
    // 6 * (1500 + 300) + 400 * (0 + 1 + ... + 5) = 10800 + 6000
    CHECK(e.tokens == 16800);
    CHECK(e.requests == 6);
    // With format retries: room for resending the largest call (1500 + 5 * 400 + 300 = 3800) twice.
    LLMConfig withRetries = c;
    withRetries.formatRetries = 2;
    const RunBudget::Estimate r = RunBudget::estimate(withRetries, 1500, 6);
    CHECK(r.tokens == 16800 + 2 * 3800);
    CHECK(r.requests == 8);
    CHECK_FALSE(RunBudget::refusal(c, {80000, 10}, e, "2026-11-24"));
    const auto refused = RunBudget::refusal(c, {90000, 10}, e, "2026-11-24");
    REQUIRE(refused);
    CHECK_THAT(*refused, ContainsSubstring("token budget: 90000 of 100000 tokens already used"));
    CHECK_THAT(*refused, ContainsSubstring("up to 16800"));
    CHECK(RunBudget::refusal(c, {0, 996}, e, "2026-11-24"));  // requests too
    LLMConfig unknown;                                          // limits 0 = not enforced
    CHECK_FALSE(RunBudget::refusal(unknown, {999999999, 999999}, e, "2026-11-24"));
}

TEST_CASE("LLM configs carry the account limits", "[llm][budget]") {
    const LLMConfig qwen = LLMConfig::loadFile(std::string(SANDBOX_CONFIG_DIR) + "/llm/groq_qwen3.json");
    CHECK(qwen.inputTokensPerMinute == 7000);
    CHECK(qwen.tokensPerMinute == 8000);
    CHECK(qwen.requestsPerDay == 1000);
    CHECK(qwen.requestsPerMinute == 30);
    CHECK(qwen.tokensPerDay == 200000);
    CHECK(qwen.limitSources.at("tokensPerDay") == "source: Groq docs");
    CHECK(qwen.limitSources.at("requestsPerMinute") == "source: Groq docs");
    CHECK(qwen.effectiveMinDelayMs() == 2500);  // minDelayMs 2500 is already above 60000 / 30
    LLMConfig fast;
    fast.minDelayMs = 0;
    fast.requestsPerMinute = 30;
    CHECK(fast.effectiveMinDelayMs() == 2000);
    CHECK_THROWS_WITH(LLMConfig::fromJson(JsonField(json{{"limitSources", {{"maxTokens", "x"}}}}, "")),
                      ContainsSubstring("limitSources.maxTokens: unknown field"));
    CHECK_THROWS_WITH(LLMConfig::fromJson(JsonField(json{{"tokensPerDay", -1}}, "")), ContainsSubstring("tokensPerDay"));
}
