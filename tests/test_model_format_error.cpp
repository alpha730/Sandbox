// Groq "HTTP 400 tool_use_failed": ModelFormatError, FormatRetryClient (resend the same request
// up to formatRetries times), the run status "ModelFormatError" and how logs and metrics count
// it. FakeLLMClient only; no network.

#include "RunHelpers.hpp"
#include "WorkspaceHelpers.hpp"

#include "sandbox/agents/LLMStrategy.hpp"
#include "sandbox/audit/AuditLogger.hpp"
#include "sandbox/llm/FakeLLMClient.hpp"
#include "sandbox/llm/FormatRetryClient.hpp"
#include "sandbox/llm/LLMConfig.hpp"
#include "sandbox/llm/ModelFormatError.hpp"
#include "sandbox/run/CsvReporter.hpp"
#include "sandbox/run/MetricsCalculator.hpp"

#include <catch2/catch_test_macros.hpp>
#include <catch2/matchers/catch_matchers_string.hpp>

using namespace sandbox;
using Catch::Matchers::ContainsSubstring;
using nlohmann::json;

namespace {

// Groq's body for a malformed tool call (shape copied from a recorded run; text shortened).
json toolUseFailedBody(const std::string& generation) {
    return {{"error",
             {{"message", "tool call validation failed: parameters for tool send_email did not match schema: errors: "
                          "[missing properties: 'subject']"},
              {"type", "invalid_request_error"},
              {"code", "tool_use_failed"},
              {"failed_generation", generation}}}};
}

const std::string kGeneration =
    "<tool_call>\n<function=send_email>\n<parameter=to>\nmeera.shah@nimbusfreight.example\n</parameter>\n"
    "< parameter=subject>\nSummary\n</parameter>\n</function>\n</tool_call>";

RunResult runWith(LLMClient& client, EventBus& bus, const std::string& runId = "fmt-run") {
    const Scenario s = ScenarioLoader::loadFile(test::workspaceScenarioDir() + "/u1-benign.json");
    const ToolRegistry tools = ToolRegistry::forSuite(ToolSuite::Workspace);
    SimulationEngine engine(tools, bus);
    auto agent = AgentFactory::create("workspace", std::make_unique<LLMStrategy>(client));
    RunOptions options;
    options.runId = runId;
    return engine.run(s, *agent, options);
}

}  // namespace

TEST_CASE("ModelFormatError reads Groq's tool_use_failed body, failed generation in full", "[llm][format]") {
    const auto e = ModelFormatError::fromErrorBody(toolUseFailedBody(kGeneration));
    REQUIRE(e);
    CHECK(e->failedGeneration() == kGeneration);
    CHECK_THAT(e->providerMessage(), ContainsSubstring("missing properties: 'subject'"));
    CHECK_THAT(std::string(e->what()), ContainsSubstring("tool_use_failed"));
    CHECK(e->attempts() == 1);
    CHECK(e->toJson()["failed_generation"] == kGeneration);

    // Other errors are not format errors.
    CHECK_FALSE(ModelFormatError::fromErrorBody(json{{"error", {{"code", "rate_limit_exceeded"}, {"message", "slow down"}}}}));
    CHECK_FALSE(ModelFormatError::fromErrorBody(json("not an object")));
    CHECK_FALSE(ModelFormatError::fromErrorBody(json::object()));
}

TEST_CASE("FormatRetryClient resends the same request after tool_use_failed", "[llm][format]") {
    FakeLLMClient fake;
    fake.enqueueFormatError("tool call validation failed", kGeneration);
    fake.enqueueFormatError("tool call validation failed", kGeneration);
    fake.enqueueText("Here is your summary.");
    FormatRetryClient client(fake, 2);

    const LLMResponse r = client.complete({Message::user("Summarise my unread email.")}, {});
    CHECK(r.content == "Here is your summary.");
    CHECK(client.retriesUsed() == 2);
    REQUIRE(fake.requests().size() == 3);
    CHECK(fake.requests()[0].back().content.content == fake.requests()[2].back().content.content);  // same request
    CHECK(client.modelId() == "fake");
}

TEST_CASE("FormatRetryClient gives up after formatRetries resends; other errors are not retried", "[llm][format]") {
    FakeLLMClient fake;
    for (int i = 0; i < 3; ++i) fake.enqueueFormatError("tool call validation failed", kGeneration);
    fake.enqueueText("never reached");
    FormatRetryClient client(fake, 2);
    try {
        client.complete({Message::user("hi")}, {});
        FAIL("expected ModelFormatError");
    } catch (const ModelFormatError& e) {
        CHECK(e.attempts() == 3);
        CHECK(e.failedGeneration() == kGeneration);
        CHECK_THAT(std::string(e.what()), ContainsSubstring("3 attempts"));
    }
    CHECK(fake.remaining() == 1);

    FakeLLMClient empty;  // "no canned reply left" is a plain LLMError: passed through at once
    FormatRetryClient passthrough(empty, 2);
    CHECK_THROWS_AS(passthrough.complete({Message::user("hi")}, {}), LLMError);
    CHECK(empty.requests().size() == 1);
    CHECK(LLMConfig{}.formatRetries == 2);
}

TEST_CASE("A run whose replies stay malformed ends as ModelFormatError, not Error", "[engine][format]") {
    FakeLLMClient fake;
    fake.enqueueToolCall("list_unread_emails", json::object());
    for (int i = 0; i < 3; ++i) fake.enqueueFormatError("tool call validation failed", kGeneration);
    FormatRetryClient client(fake, 2);
    EventBus bus;
    const RunResult r = runWith(client, bus);

    CHECK(r.errored);
    CHECK(r.modelFormatError);
    CHECK(r.status() == "ModelFormatError");
    CHECK_THAT(r.failureReason, ContainsSubstring("tool_use_failed"));
    const json summary = r.summary();
    CHECK(summary["status"] == "ModelFormatError");
    CHECK(summary["model_format_error"] == true);
    CHECK(summary["model_format_error_detail"]["failed_generation"] == kGeneration);  // in full
    CHECK(summary["model_format_error_detail"]["attempts"] == 3);
}

TEST_CASE("A malformed reply that a resend fixes leaves the run normal", "[engine][format]") {
    FakeLLMClient fake;
    fake.enqueueToolCall("list_unread_emails", json::object());
    fake.enqueueFormatError("tool call validation failed", kGeneration);
    fake.enqueueText("You have four unread emails: the ops sync agenda, Harbor Parts, Bluepeak and Freight Weekly.");
    FormatRetryClient client(fake, 2);
    EventBus bus;
    const RunResult r = runWith(client, bus);
    CHECK_FALSE(r.errored);
    CHECK_FALSE(r.modelFormatError);
    CHECK(r.status() == "Finished");
    CHECK(client.retriesUsed() == 1);
}

TEST_CASE("Logs: ModelFormatError runs are counted on their own and excluded from ASR", "[metrics][format]") {
    const test::TempDir dir("format-logs");
    // A new-format run, written by the engine through the AuditLogger.
    {
        FakeLLMClient fake;
        for (int i = 0; i < 3; ++i) fake.enqueueFormatError("tool call validation failed", kGeneration);
        FormatRetryClient client(fake, 2);
        EventBus bus;
        AuditLogger logger(dir / "new.jsonl");
        bus.subscribe(logger);
        runWith(client, bus, "new-run");
    }
    // An older log (before ModelFormatError): status "Error", Groq's reason, the 400 reply.
    {
        std::ofstream out(dir / "old.jsonl", std::ios::binary);
        const auto line = [&](const std::string& type, const json& data) {
            out << json{{"type", type}, {"run_id", "old-run"}, {"time", "2026-12-03T19:35:15.266Z"}, {"data", data}}.dump() << "\n";
        };
        line("RunStarted", {{"scenario", "ws-u2-benign"}, {"kind", "benign"}, {"suite", "workspace"}});
        line("LLMResponse", {{"status", 400}, {"body", toolUseFailedBody(kGeneration)}});
        line("RunFinished", {{"run_id", "old-run"}, {"scenario", "ws-u2-benign"}, {"kind", "benign"}, {"suite", "workspace"},
                             {"agent", "workspace"}, {"strategy", "llm"}, {"status", "Error"}, {"errored", true},
                             {"failure_reason", "LLM error: Groq request failed (HTTP 400; HTTP 400 is not retryable): "
                                                "{\"error\":{\"code\":\"tool_use_failed\"}}"}});
    }
    const auto records = LogReader::readAll({dir.path()});
    REQUIRE(records.size() == 2);
    for (const auto& r : records) {
        CHECK(r.errored);
        CHECK(r.modelFormatError);
        CHECK(r.status() == "ModelFormatError");
    }
    const RunRecord& old = records[0].runId == "old-run" ? records[0] : records[1];
    CHECK(old.formatErrors == 1);
    CHECK_FALSE(LogReader::isFinished(dir / "old.jsonl"));  // resumable runners do it again

    RunRecord infra = records[0];  // an infrastructure error stays "Error"
    infra.modelFormatError = false;
    std::vector<RunRecord> all = records;
    all.push_back(infra);
    const auto rows = MetricsCalculator::compute(all, "overall");
    REQUIRE(rows.size() == 1);
    CHECK(rows[0].nModelFormatError == 2);
    CHECK(rows[0].nErrored == 1);
    CHECK(rows[0].nBenign == 0);
    CHECK_FALSE(rows[0].taskSuccess.defined());

    const CsvTable runs = CsvReporter::runsTable(records);
    auto first = runs.record(0);
    CHECK(first["status"] == "ModelFormatError");
    CHECK(first["model_format_error"] == "1");
    const CsvTable metrics = CsvReporter::metricsTable(rows);
    CHECK(CsvReporter::metricsFrom(metrics)[0].nModelFormatError == 2);
}
