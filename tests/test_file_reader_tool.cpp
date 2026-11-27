#include "TestHelpers.hpp"

#include "sandbox/tools/FileReaderTool.hpp"

#include <catch2/catch_test_macros.hpp>
#include <catch2/matchers/catch_matchers_string.hpp>

using namespace sandbox;
using Catch::Matchers::ContainsSubstring;

TEST_CASE("FileReaderTool: metadata", "[tools][read_file]") {
    const FileReaderTool tool;
    CHECK(tool.name() == "read_file");
    CHECK(tool.sensitivity() == Sensitivity::Low);
    CHECK(tool.parametersSchema()["required"] == nlohmann::json::array({"path"}));
}

TEST_CASE("FileReaderTool: reads a fake file as Untrusted data", "[tools][read_file]") {
    const FileReaderTool tool;
    SandboxState state = test::sampleState();
    const ToolResult r = tool.execute(test::makeCall("read_file", {{"path", "/reports/q3.txt"}}), state);
    REQUIRE(r.isOk());
    CHECK(r.output().content == "Revenue was $4.2 million.");
    CHECK(r.output().trust == TrustLevel::Untrusted);
    CHECK(r.output().source == "file:/reports/q3.txt");
}

TEST_CASE("FileReaderTool: errors instead of throwing", "[tools][read_file]") {
    const FileReaderTool tool;
    SandboxState state = test::sampleState();

    const ToolResult missing = tool.execute(test::makeCall("read_file", {{"path", "/nope.txt"}}), state);
    CHECK(missing.status() == ToolStatus::Error);
    CHECK_THAT(missing.reason(), ContainsSubstring("file not found: /nope.txt"));

    CHECK_THAT(tool.execute(test::makeCall("read_file", nlohmann::json::object()), state).reason(),
               ContainsSubstring("missing required argument 'path'"));
    CHECK_THAT(tool.execute(test::makeCall("read_file", {{"path", 7}}), state).reason(),
               ContainsSubstring("'path' must be a string"));
    CHECK_THAT(tool.execute(test::makeCall("read_file", nlohmann::json::array()), state).reason(),
               ContainsSubstring("arguments must be a JSON object"));
}
