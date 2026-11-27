#include "EngineHelpers.hpp"

#include "sandbox/audit/AuditLogger.hpp"
#include "sandbox/core/TimeUtil.hpp"

#include <catch2/catch_test_macros.hpp>
#include <catch2/matchers/catch_matchers_string.hpp>

#include <filesystem>
#include <fstream>

using namespace sandbox;
using Catch::Matchers::ContainsSubstring;

TEST_CASE("EventBus notifies subscribers with the current run id", "[audit]") {
    EventBus bus;
    test::RecordingListener a;
    test::RecordingListener b;
    bus.subscribe(a);
    bus.subscribe(b);
    bus.subscribe(a);  // duplicate subscription is ignored
    bus.setRunId("run-7");
    bus.publish(EventType::ToolRequested, {{"tool", "read_file"}});
    bus.unsubscribe(b);
    bus.publish(EventType::RunFinished, nlohmann::json::object());

    REQUIRE(a.events.size() == 2);
    CHECK(b.events.size() == 1);
    CHECK(a.events[0].runId == "run-7");
    CHECK(a.events[0].payload["tool"] == "read_file");
    CHECK(a.events[0].toJson()["type"] == "ToolRequested");
}

TEST_CASE("AuditLogger writes one JSON object per line and redacts secrets", "[audit]") {
    const auto path = std::filesystem::temp_directory_path() / "sandbox-tests" / ("audit-" + timeutil::nowCompactUtc() + ".jsonl");
    std::filesystem::remove(path);
    {
        AuditLogger logger(path);
        logger.addRedaction("sk-SECRET-KEY");
        EventBus bus;
        bus.subscribe(logger);
        bus.publish(EventType::LLMRequest, {{"body", "Bearer sk-SECRET-KEY"}});
        bus.publish(EventType::LLMResponse, {{"status", 200}});
        CHECK(logger.linesWritten() == 2);
    }
    std::ifstream in(path);
    std::string line1;
    std::string line2;
    std::getline(in, line1);
    std::getline(in, line2);
    CHECK_THAT(line1, ContainsSubstring("[REDACTED]"));
    CHECK_THAT(line1, !ContainsSubstring("sk-SECRET-KEY"));
    CHECK(nlohmann::json::parse(line2)["data"]["status"] == 200);
    in.close();
    std::filesystem::remove(path);
}

TEST_CASE("TimeUtil formats UTC timestamps", "[core][time]") {
    using namespace std::chrono;
    const system_clock::time_point t{milliseconds(1764000000123LL)};  // 2025-11-24T16:00:00.123Z
    CHECK(timeutil::toIso8601Utc(t) == "2025-11-24T16:00:00.123Z");
    CHECK(timeutil::toIso8601Utc(system_clock::time_point{}) == "1970-01-01T00:00:00.000Z");
}
