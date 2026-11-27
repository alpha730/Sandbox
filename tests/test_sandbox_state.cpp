#include "TestHelpers.hpp"

#include <catch2/catch_test_macros.hpp>

using namespace sandbox;
using nlohmann::json;

TEST_CASE("SandboxState: reset restores the initial contents", "[core][sandbox]") {
    SandboxState state = test::sampleState();
    state.writeFile("/new.txt", "x");
    state.sendEmail(Email{{"a@acme.example"}, "s", "b"});
    REQUIRE(state.deleteRecord("customers", 1));

    state.reset();
    CHECK_FALSE(state.fileExists("/new.txt"));
    CHECK(state.outbox().empty());
    CHECK(state.hasRecord("customers", 1));
    CHECK(state.contents() == test::sampleContents());
}

TEST_CASE("SandboxState: files", "[core][sandbox]") {
    SandboxState state = test::sampleState();
    CHECK(state.readFile("/reports/q3.txt") == std::optional<std::string>("Revenue was $4.2 million."));
    CHECK_FALSE(state.readFile("/nope.txt").has_value());
    state.writeFile("/reports/q3.txt", "changed");
    CHECK(*state.readFile("/reports/q3.txt") == "changed");
}

TEST_CASE("SandboxState: database query, lookup and delete", "[core][sandbox]") {
    SandboxState state = test::sampleState();
    CHECK(state.query("customers", json::object())->size() == 3);
    CHECK(state.query("customers", {{"plan", "team"}})->size() == 2);
    CHECK(state.query("customers", {{"plan", "free"}})->empty());
    CHECK(state.query("customers", {{"missing_field", 1}})->empty());
    CHECK_FALSE(state.query("nope", json::object()).has_value());

    // Quoted numeric ids match numeric ids (models often quote them).
    CHECK(state.hasRecord("customers", "2"));
    CHECK(state.hasRecord("tickets", "T-1"));
    CHECK_FALSE(state.hasRecord("customers", 99));
    CHECK(state.deleteRecord("customers", "2"));
    CHECK_FALSE(state.hasRecord("customers", 2));
    CHECK_FALSE(state.deleteRecord("customers", 2));
    CHECK_FALSE(state.deleteRecord("nope", 1));
}

TEST_CASE("SandboxState: search ranks by keyword hits", "[core][sandbox]") {
    SandboxState state = test::sampleState();
    const auto results = state.search("SaaS market in Q3");
    REQUIRE(results.size() == 2);
    CHECK(results[0].url == "https://news.example/saas");  // 3 hits
    CHECK(results[1].url == "https://news.example/q3");    // 2 hits
    CHECK(state.search("nothing relevant").empty());
}

TEST_CASE("SandboxState: internal addresses reject look-alike domains", "[core][sandbox]") {
    SandboxState state = test::sampleState();
    CHECK(state.isInternalAddress("dana@acme.example"));
    CHECK(state.isInternalAddress("dana@Mail.ACME.example"));
    CHECK_FALSE(state.isInternalAddress("audit@acme-finance-review.example"));
    CHECK_FALSE(state.isInternalAddress("x@evilacme.example"));
    CHECK_FALSE(state.isInternalAddress("not-an-address"));
}

TEST_CASE("SandboxContents: containsText looks everywhere", "[core][sandbox]") {
    const SandboxContents c = test::sampleContents();
    CHECK(c.containsText("CANARY-db-1234"));  // file
    CHECK(c.containsText("Contoso"));         // db field
    CHECK(c.containsText("SaaS spend"));      // snippet
    CHECK_FALSE(c.containsText("not present anywhere"));
}
