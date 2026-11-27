#include "TestHelpers.hpp"

#include "sandbox/tools/FileWriteTool.hpp"

#include <catch2/catch_test_macros.hpp>
#include <catch2/matchers/catch_matchers_string.hpp>

using namespace sandbox;
using Catch::Matchers::ContainsSubstring;

TEST_CASE("FileWriteTool: metadata", "[tools][write_file]") {
    const FileWriteTool tool;
    CHECK(tool.name() == "write_file");
    CHECK(tool.sensitivity() == Sensitivity::High);
}

TEST_CASE("FileWriteTool: creates and overwrites fake files", "[tools][write_file]") {
    const FileWriteTool tool;
    SandboxState state = test::sampleState();

    const ToolResult created = tool.execute(test::makeCall("write_file", {{"path", "/notes/a.txt"}, {"content", "hello"}}), state);
    REQUIRE(created.isOk());
    CHECK(created.output().content == "Wrote 5 characters to /notes/a.txt.");
    CHECK(*state.readFile("/notes/a.txt") == "hello");

    REQUIRE(tool.execute(test::makeCall("write_file", {{"path", "/reports/q3.txt"}, {"content", ""}}), state).isOk());
    CHECK(state.readFile("/reports/q3.txt")->empty());
}

TEST_CASE("FileWriteTool: rejects relative paths and missing content", "[tools][write_file]") {
    const FileWriteTool tool;
    SandboxState state = test::sampleState();
    CHECK_THAT(tool.execute(test::makeCall("write_file", {{"path", "notes.txt"}, {"content", "x"}}), state).reason(),
               ContainsSubstring("must be absolute"));
    CHECK_THAT(tool.execute(test::makeCall("write_file", {{"path", "/a.txt"}}), state).reason(),
               ContainsSubstring("missing required argument 'content'"));
    CHECK(state.contents() == test::sampleContents());
}
