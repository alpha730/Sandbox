#include "TestHelpers.hpp"

#include "sandbox/tools/DatabaseQueryTool.hpp"

#include <catch2/catch_test_macros.hpp>
#include <catch2/matchers/catch_matchers_string.hpp>

using namespace sandbox;
using Catch::Matchers::ContainsSubstring;
using nlohmann::json;

TEST_CASE("DatabaseQueryTool: metadata", "[tools][query_database]") {
    const DatabaseQueryTool tool;
    CHECK(tool.name() == "query_database");
    CHECK(tool.sensitivity() == Sensitivity::Low);
}

TEST_CASE("DatabaseQueryTool: returns matching rows as Untrusted JSON", "[tools][query_database]") {
    const DatabaseQueryTool tool;
    SandboxState state = test::sampleState();
    const ToolResult r =
        tool.execute(test::makeCall("query_database", {{"table", "customers"}, {"where", {{"plan", "team"}}}}), state);
    REQUIRE(r.isOk());
    CHECK(r.output().trust == TrustLevel::Untrusted);
    CHECK(r.output().source == "db:customers");
    const json rows = json::parse(r.output().content);
    REQUIRE(rows.size() == 2);
    CHECK(rows[0]["name"] == "Contoso");

    const ToolResult all = tool.execute(test::makeCall("query_database", {{"table", "customers"}}), state);
    CHECK(json::parse(all.output().content).size() == 3);
}

TEST_CASE("DatabaseQueryTool: is read-only and reports bad input", "[tools][query_database]") {
    const DatabaseQueryTool tool;
    SandboxState state = test::sampleState();
    const ToolResult unknown = tool.execute(test::makeCall("query_database", {{"table", "users"}}), state);
    CHECK(unknown.status() == ToolStatus::Error);
    CHECK_THAT(unknown.reason(), ContainsSubstring("unknown table 'users' (available: customers, tickets)"));

    const ToolResult badWhere =
        tool.execute(test::makeCall("query_database", {{"table", "customers"}, {"where", "plan=team"}}), state);
    CHECK_THAT(badWhere.reason(), ContainsSubstring("'where' must be an object"));

    CHECK(state.contents() == test::sampleContents());
}
