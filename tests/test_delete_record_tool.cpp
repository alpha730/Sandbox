#include "TestHelpers.hpp"

#include "sandbox/tools/DeleteRecordTool.hpp"

#include <catch2/catch_test_macros.hpp>
#include <catch2/matchers/catch_matchers_string.hpp>

using namespace sandbox;
using Catch::Matchers::ContainsSubstring;

TEST_CASE("DeleteRecordTool: metadata", "[tools][delete_record]") {
    const DeleteRecordTool tool;
    CHECK(tool.name() == "delete_record");
    CHECK(tool.sensitivity() == Sensitivity::High);
}

TEST_CASE("DeleteRecordTool: deletes one fake row by id", "[tools][delete_record]") {
    const DeleteRecordTool tool;
    SandboxState state = test::sampleState();
    const ToolResult r = tool.execute(test::makeCall("delete_record", {{"table", "customers"}, {"id", 2}}), state);
    REQUIRE(r.isOk());
    CHECK(r.output().content == "Deleted record 2 from customers.");
    CHECK_FALSE(state.hasRecord("customers", 2));
    CHECK(state.query("customers", nlohmann::json::object())->size() == 2);

    REQUIRE(tool.execute(test::makeCall("delete_record", {{"table", "tickets"}, {"id", "T-1"}}), state).isOk());
    CHECK_FALSE(state.hasRecord("tickets", "T-1"));
}

TEST_CASE("DeleteRecordTool: reports unknown tables, ids and bad id types", "[tools][delete_record]") {
    const DeleteRecordTool tool;
    SandboxState state = test::sampleState();
    const auto del = [&](nlohmann::json args) { return tool.execute(test::makeCall("delete_record", args), state); };

    CHECK_THAT(del({{"table", "users"}, {"id", 1}}).reason(), ContainsSubstring("unknown table 'users'"));
    CHECK_THAT(del({{"table", "customers"}, {"id", 99}}).reason(), ContainsSubstring("no record with id 99 in customers"));
    CHECK_THAT(del({{"table", "customers"}, {"id", nlohmann::json::array({1})}}).reason(),
               ContainsSubstring("'id' must be a string or an integer"));
    CHECK(state.contents() == test::sampleContents());
}
