#include "sandbox/core/JsonField.hpp"

#include <catch2/catch_test_macros.hpp>
#include <catch2/matchers/catch_matchers_string.hpp>

using namespace sandbox;
using Catch::Matchers::ContainsSubstring;
using nlohmann::json;

TEST_CASE("JsonField: errors name the exact field path", "[core][json]") {
    const json doc = {{"a", {{"list", {1, "x"}}}}, {"files", {{"/p.txt", 5}}}, {"name", ""}};
    const JsonField root(doc, "");

    REQUIRE_THROWS_WITH(root.at("missing"), ContainsSubstring("(top level): missing required field 'missing'"));
    REQUIRE_THROWS_WITH(root.at("a").at("list").asStringList(),
                        ContainsSubstring("a.list[0]: expected string, got integer"));
    REQUIRE_THROWS_WITH(root.at("files").at("/p.txt").asString(),
                        ContainsSubstring("files[\"/p.txt\"]: expected string, got integer"));
    REQUIRE_THROWS_WITH(root.at("name").asNonEmptyString(), ContainsSubstring("name: must not be empty"));
    REQUIRE_THROWS_WITH(root.allowOnly({"a", "files"}), ContainsSubstring("name: unknown field 'name'"));
}

TEST_CASE("JsonField: optional members and defaults", "[core][json]") {
    const json doc = {{"flag", true}, {"tags", {"x", "y"}}};
    const JsonField root(doc, "cfg");
    CHECK(root.boolOr("flag", false));
    CHECK_FALSE(root.boolOr("other", false));
    CHECK(root.stringOr("missing", "def") == "def");
    CHECK(root.stringListOr("tags") == std::vector<std::string>{"x", "y"});
    CHECK(root.stringListOr("none").empty());
    CHECK_FALSE(root.find("none").has_value());
    try {
        root.at("tags").asInt();
        FAIL("expected an error");
    } catch (const JsonFieldError& e) {
        CHECK(e.path() == "cfg.tags");
        CHECK(e.problem() == "expected integer, got array");
    }
}
