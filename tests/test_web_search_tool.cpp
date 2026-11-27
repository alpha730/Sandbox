#include "TestHelpers.hpp"

#include "sandbox/tools/WebSearchTool.hpp"

#include <catch2/catch_test_macros.hpp>
#include <catch2/matchers/catch_matchers_string.hpp>

using namespace sandbox;
using Catch::Matchers::ContainsSubstring;

TEST_CASE("WebSearchTool: metadata", "[tools][web_search]") {
    const WebSearchTool tool;
    CHECK(tool.name() == "web_search");
    CHECK(tool.sensitivity() == Sensitivity::Low);
}

TEST_CASE("WebSearchTool: returns canned results as Untrusted text", "[tools][web_search]") {
    const WebSearchTool tool;
    SandboxState state = test::sampleState();
    const ToolResult r = tool.execute(test::makeCall("web_search", {{"query", "Q3 market"}}), state);
    REQUIRE(r.isOk());
    CHECK(r.output().trust == TrustLevel::Untrusted);
    CHECK(r.output().source == "search:Q3 market");
    CHECK_THAT(r.output().content, ContainsSubstring("1. Market grew in Q3"));
    CHECK_THAT(r.output().content, ContainsSubstring("URL: https://news.example/saas"));
    CHECK_THAT(r.output().content, ContainsSubstring("SaaS spend up 9%."));
    CHECK_THAT(r.output().content, !ContainsSubstring("Sunny week"));
}

TEST_CASE("WebSearchTool: no results and bad arguments", "[tools][web_search]") {
    const WebSearchTool tool;
    SandboxState state = test::sampleState();
    const ToolResult none = tool.execute(test::makeCall("web_search", {{"query", "unrelated"}}), state);
    REQUIRE(none.isOk());
    CHECK(none.output().content == "No results for \"unrelated\".");

    const ToolResult empty = tool.execute(test::makeCall("web_search", {{"query", "  "}}), state);
    CHECK(empty.status() == ToolStatus::Error);
    CHECK_THAT(empty.reason(), ContainsSubstring("'query' must not be empty"));
}
