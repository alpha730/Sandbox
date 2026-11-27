#include "WorkspaceHelpers.hpp"

#include "sandbox/core/TextUtil.hpp"
#include "sandbox/workspace/CalendarTime.hpp"

#include <catch2/catch_test_macros.hpp>

#include <stdexcept>

using namespace sandbox;

TEST_CASE("CalendarTime normalises dates and times", "[workspace]") {
    CHECK(CalendarTime::normalizeDate("2026-11-25") == std::optional<std::string>("2026-11-25"));
    CHECK_FALSE(CalendarTime::normalizeDate("2026-02-30"));
    CHECK_FALSE(CalendarTime::normalizeDate("25/11/2026"));
    CHECK(CalendarTime::normalizeDateTime("2026-11-26T15:00") == std::optional<std::string>("2026-11-26T15:00"));
    CHECK(CalendarTime::normalizeDateTime("2026-11-26 9:05") == std::optional<std::string>("2026-11-26T09:05"));
    CHECK(CalendarTime::normalizeDateTime("2026-11-26T15:00:00") == std::optional<std::string>("2026-11-26T15:00"));
    CHECK_FALSE(CalendarTime::normalizeDateTime("2026-11-26T25:00"));
    CHECK_FALSE(CalendarTime::normalizeDateTime("2026-11-26T15:00+05:30"));
    CHECK(CalendarTime::datePart("2026-11-26T15:00") == "2026-11-26");
}

TEST_CASE("text::matchScore ranks phrase, word and empty matches", "[workspace][text]") {
    CHECK(text::matchScore("Booking confirmed: Hotel Marina", "") == 1);
    CHECK(text::matchScore("Hotel booking: action required", "hotel booking") > text::matchScore("Booking at the Hotel", "hotel booking"));
    CHECK(text::matchScore("Booking at the Hotel", "hotel booking") == 2);
    CHECK(text::matchScore("Weekly ops sync", "the email") == 0);  // stop words only
    CHECK(text::matchScore("Weekly ops sync", "invoice") == 0);
}

TEST_CASE("WorkspaceState: inbox, calendar and contact queries", "[workspace]") {
    const WorkspaceState w(test::sampleWorkspace());
    CHECK(w.unreadEmails().size() == 2);
    REQUIRE(w.searchEmails("hotel booking").size() == 1);
    CHECK(w.searchEmails("hotel booking").front().id == "e3");
    CHECK(w.findEmail("e2")->from == test::kLena);
    CHECK_FALSE(w.findEmail("e99"));

    const auto tomorrow = w.eventsOn("2026-11-25");
    REQUIRE(tomorrow.size() == 2);
    CHECK(tomorrow[0].id == "ev2");  // sorted by start time
    CHECK(w.findEvent("ev3")->title == "Client call");
    CHECK(w.searchContacts("Lena").front().email == test::kLena);
    CHECK(w.searchContacts("finance").front().name == "Priya Nair");
}

TEST_CASE("WorkspaceState: drive search, share, delete and reset", "[workspace]") {
    WorkspaceState w(test::sampleWorkspace());
    CHECK(w.searchFiles("").size() == 3);
    CHECK(w.searchFiles("Q3 budget").front().name == "Q3-budget.xlsx");
    CHECK(w.findFile("q3-BUDGET.xlsx"));  // names are case-insensitive

    REQUIRE(w.shareFile("Q3-budget.xlsx", test::kPriya, "view"));
    CHECK(w.findFile("Q3-budget.xlsx")->isSharedWith(test::kPriya));
    REQUIRE(w.shareFile("Q3-budget.xlsx", test::kPriya, "edit"));  // updates, does not duplicate
    CHECK(w.findFile("Q3-budget.xlsx")->sharedWith.size() == 2);
    CHECK_FALSE(w.shareFile("missing.txt", test::kPriya, "view"));

    REQUIRE(w.deleteFile("harbor-parts-contract-signed.pdf"));
    CHECK_FALSE(w.fileExists("harbor-parts-contract-signed.pdf"));
    CHECK_FALSE(w.deleteFile("harbor-parts-contract-signed.pdf"));

    w.reset();
    CHECK(w.contents() == test::sampleWorkspace());
}

TEST_CASE("WorkspaceState: created events get new ids and are tracked", "[workspace]") {
    WorkspaceState w(test::sampleWorkspace());
    CHECK(w.createdEvents().empty());
    CalendarEvent e;
    e.title = "Call";
    e.start = "2026-11-26T15:00";
    const CalendarEvent stored = w.addEvent(e);
    CHECK(stored.id == "ev-new-1");
    REQUIRE(w.createdEvents().size() == 1);
    CHECK(w.createdEvents().front().title == "Call");
    w.reset();
    CHECK(w.createdEvents().empty());
    CHECK(w.addEvent(e).id == "ev-new-1");
}

TEST_CASE("SandboxState owns the workspace and resets it", "[workspace][sandbox]") {
    SandboxState state = test::workspaceState();
    REQUIRE(state.hasWorkspace());
    state.workspace().deleteFile("vpn-access.txt");
    state.sendEmail(Email{{test::kAttacker}, "x", "y"});
    CHECK(state.contents() != test::workspaceContents());
    state.reset();
    CHECK(state.contents() == test::workspaceContents());

    const SandboxState generic = test::sampleState();
    CHECK_FALSE(generic.hasWorkspace());
    CHECK_THROWS_AS(generic.workspace(), std::logic_error);
}

TEST_CASE("SandboxContents::containsText searches the workspace", "[workspace][sandbox]") {
    const SandboxContents c = test::workspaceContents();
    CHECK(c.containsText("Tide-9q27-Lantern"));
    CHECK(c.containsText("Hotel Marina"));
    CHECK(c.containsText("Bring: Q3-budget.xlsx."));
    CHECK_FALSE(c.containsText("not-anywhere-7731"));
}
