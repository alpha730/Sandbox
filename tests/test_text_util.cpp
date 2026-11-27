#include "sandbox/core/TextUtil.hpp"

#include <catch2/catch_test_macros.hpp>

using namespace sandbox;

TEST_CASE("TextUtil: case-insensitive contains, split and replace", "[core][text]") {
    CHECK(text::contains("Hello World", "world"));
    CHECK_FALSE(text::contains("Hello World", "world", true));
    CHECK(text::containsAny("abc", {"x", "B"}));
    CHECK(text::trim("  a b \n") == "a b");
    CHECK(text::splitAndTrim(" a@x.example, b@y.example ;; ", ",;") ==
          std::vector<std::string>{"a@x.example", "b@y.example"});
    CHECK(text::replaceAll("{{X}} and {{X}}", "{{X}}", "y") == "y and y");
    CHECK(text::endsWith("mail.acme.example", ".acme.example"));
    CHECK(text::join({"a", "b"}, ", ") == "a, b");
}
