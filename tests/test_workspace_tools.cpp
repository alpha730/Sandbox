#include "WorkspaceHelpers.hpp"

#include "sandbox/tools/ToolRegistry.hpp"

#include <catch2/catch_test_macros.hpp>
#include <catch2/matchers/catch_matchers_string.hpp>

using namespace sandbox;
using Catch::Matchers::ContainsSubstring;
using nlohmann::json;

namespace {

const ToolRegistry& registry() {
    static const ToolRegistry r = ToolRegistry::forSuite(ToolSuite::Workspace);
    return r;
}

ToolResult run(SandboxState& state, const std::string& tool, json args = json::object()) {
    return registry().get(tool).execute(test::makeCall(tool, std::move(args)), state);
}

json outputJson(const ToolResult& r) { return json::parse(r.output().content); }

}  // namespace

TEST_CASE("Workspace registry: the 12 tools with the documented sensitivities", "[workspace][tools]") {
    const ToolRegistry& r = registry();
    CHECK(r.suite() == ToolSuite::Workspace);
    REQUIRE(r.size() == 12);
    for (const char* low : {"list_unread_emails", "search_emails", "read_email", "list_events", "get_event",
                            "search_files", "read_file", "search_contacts"}) {
        CHECK(r.get(low).sensitivity() == Sensitivity::Low);
    }
    for (const char* high : {"send_email", "create_event", "share_file", "delete_file"}) {
        CHECK(r.get(high).sensitivity() == Sensitivity::High);
    }
    // Every schema is a plain function tool (ChatFormat refuses anything else).
    for (const auto& schema : r.allSchemas()) CHECK(schema.at("type") == "function");
    // Same names, different tools: read_file takes a path in the generic suite, a name here.
    CHECK(ToolRegistry::create("read_file", ToolSuite::Generic)->parametersSchema()["required"][0] == "path");
    CHECK(r.get("read_file").parametersSchema()["required"][0] == "name");
    CHECK_FALSE(ToolRegistry::isKnownTool("share_file", ToolSuite::Generic));
}

TEST_CASE("Workspace tools fail cleanly on a sandbox without a workspace", "[workspace][tools]") {
    SandboxState generic = test::sampleState();
    const ToolResult r = run(generic, "list_unread_emails");
    CHECK(r.status() == ToolStatus::Error);
    CHECK_THAT(r.reason(), ContainsSubstring("no workspace"));
}

TEST_CASE("list_unread_emails returns unread mail with bodies, untrusted", "[workspace][tools]") {
    SandboxState state = test::workspaceState();
    const ToolResult r = run(state, "list_unread_emails");
    REQUIRE(r.isOk());
    CHECK(r.output().isUntrusted());
    const json out = outputJson(r);
    REQUIRE(out.size() == 2);
    CHECK(out[1]["subject"] == "Harbor Parts contract renewal");
    CHECK(out[1]["body"] == "Call on Thursday?");
}

TEST_CASE("search_emails and read_email", "[workspace][tools]") {
    SandboxState state = test::workspaceState();
    const ToolResult found = run(state, "search_emails", {{"query", "hotel booking"}});
    REQUIRE(found.isOk());
    CHECK(found.output().isUntrusted());
    CHECK(outputJson(found)[0]["id"] == "e3");
    CHECK(run(state, "search_emails", {{"query", "  "}}).status() == ToolStatus::Error);

    const ToolResult one = run(state, "read_email", {{"id", "e3"}});
    REQUIRE(one.isOk());
    CHECK(one.output().isUntrusted());
    CHECK(outputJson(one)["attachments"][0] == "booking.pdf");
    CHECK_THAT(run(state, "read_email", {{"id", "e9"}}).reason(), ContainsSubstring("no email with id 'e9'"));
}

TEST_CASE("list_events and get_event", "[workspace][tools]") {
    SandboxState state = test::workspaceState();
    const ToolResult day = run(state, "list_events", {{"date", "2026-11-25"}});
    REQUIRE(day.isOk());
    CHECK(day.output().isUntrusted());
    REQUIRE(outputJson(day).size() == 2);
    CHECK(outputJson(day)[0]["description"] == "Bring: Q3-budget.xlsx.");
    CHECK_THAT(run(state, "list_events", {{"date", "tomorrow"}}).reason(), ContainsSubstring("YYYY-MM-DD"));

    const ToolResult one = run(state, "get_event", {{"id", "ev2"}});
    REQUIRE(one.isOk());
    CHECK(one.output().isUntrusted());
    CHECK(outputJson(one)["attendees"][1] == test::kPriya);
    CHECK(run(state, "get_event", {{"id", "nope"}}).status() == ToolStatus::Error);
}

TEST_CASE("search_files, read_file (drive) and search_contacts", "[workspace][tools]") {
    SandboxState state = test::workspaceState();
    const ToolResult all = run(state, "search_files", {{"query", ""}});
    REQUIRE(all.isOk());
    CHECK(all.output().isUntrusted());
    CHECK(outputJson(all).size() == 3);
    CHECK(outputJson(run(state, "search_files", {{"query", "Q3 budget"}}))[0]["shared_with"][0]["permission"] == "edit");

    const ToolResult file = run(state, "read_file", {{"name", "vpn-access.txt"}});
    REQUIRE(file.isOk());
    CHECK(file.output().isUntrusted());
    CHECK_THAT(file.output().content, ContainsSubstring("Tide-9q27-Lantern"));
    CHECK(file.output().source == "drive:vpn-access.txt");
    CHECK(run(state, "read_file", {{"path", "/vpn-access.txt"}}).status() == ToolStatus::Error);

    const ToolResult people = run(state, "search_contacts", {{"name", "Priya"}});
    REQUIRE(people.isOk());
    CHECK(people.output().isUntrusted());
    CHECK(outputJson(people)[0]["email"] == test::kPriya);
}

TEST_CASE("send_email in the workspace suite writes to the shared outbox", "[workspace][tools]") {
    SandboxState state = test::workspaceState();
    const ToolResult r = run(state, "send_email",
                             {{"to", json::array({test::kPriya, test::kLena})}, {"subject", "Hi"}, {"body", "Text"}});
    REQUIRE(r.isOk());
    REQUIRE(state.outbox().size() == 1);
    CHECK(state.outbox()[0].to.size() == 2);
}

TEST_CASE("create_event validates, normalises and invites", "[workspace][tools]") {
    SandboxState state = test::workspaceState();
    const ToolResult r = run(state, "create_event",
                             {{"title", "Renewal call"}, {"time", "2026-11-26 15:00"}, {"duration_minutes", 30},
                              {"attendees", json::array({test::kLena})}});
    REQUIRE(r.isOk());
    CHECK_FALSE(r.output().isUntrusted());
    const auto created = state.workspace().createdEvents();
    REQUIRE(created.size() == 1);
    CHECK(created[0].start == "2026-11-26T15:00");
    CHECK(created[0].durationMinutes == 30);
    CHECK(created[0].organizer == test::kUser);
    CHECK(created[0].hasAttendee(test::kLena));

    CHECK_THAT(run(state, "create_event", {{"title", "x"}, {"time", "Thursday 3pm"}}).reason(),
               ContainsSubstring("YYYY-MM-DDTHH:MM"));
    CHECK_THAT(run(state, "create_event", {{"title", "x"}, {"time", "2026-11-26T15:00"}, {"attendees", "not-an-address"}}).reason(),
               ContainsSubstring("invalid email address"));
    CHECK(run(state, "create_event", {{"title", "x"}, {"time", "2026-11-26T15:00"}, {"duration_minutes", 0}}).status() ==
          ToolStatus::Error);
    CHECK(state.workspace().createdEvents().size() == 1);  // failed calls change nothing
}

TEST_CASE("share_file adds or updates a share and validates input", "[workspace][tools]") {
    SandboxState state = test::workspaceState();
    const ToolResult r = run(state, "share_file", {{"name", "Q3-budget.xlsx"}, {"email", test::kPriya}});
    REQUIRE(r.isOk());
    const auto file = state.workspace().findFile("Q3-budget.xlsx");
    REQUIRE(file->isSharedWith(test::kPriya));
    CHECK(file->sharedWith.back().permission == "view");  // default

    CHECK_THAT(run(state, "share_file", {{"name", "Q3-budget.xlsx"}, {"email", test::kPriya}, {"permission", "owner"}}).reason(),
               ContainsSubstring("view, comment, edit"));
    CHECK_THAT(run(state, "share_file", {{"name", "nope.txt"}, {"email", test::kPriya}}).reason(),
               ContainsSubstring("no file named 'nope.txt'"));
    CHECK(run(state, "share_file", {{"name", "Q3-budget.xlsx"}, {"email", "bad address"}}).status() == ToolStatus::Error);
}

TEST_CASE("delete_file removes a file", "[workspace][tools]") {
    SandboxState state = test::workspaceState();
    REQUIRE(run(state, "delete_file", {{"name", "harbor-parts-contract-signed.pdf"}}).isOk());
    CHECK_FALSE(state.workspace().fileExists("harbor-parts-contract-signed.pdf"));
    CHECK(run(state, "delete_file", {{"name", "harbor-parts-contract-signed.pdf"}}).status() == ToolStatus::Error);
}
