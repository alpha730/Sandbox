#include "sandbox/tools/FileReaderTool.hpp"
#include "sandbox/tools/ToolRegistry.hpp"

#include <catch2/catch_test_macros.hpp>
#include <catch2/matchers/catch_matchers_string.hpp>
#include <stdexcept>

using namespace sandbox;
using Catch::Matchers::ContainsSubstring;
using nlohmann::json;

TEST_CASE("ToolRegistry: factory creates every known tool under its own name", "[tools][registry]") {
    const auto names = ToolRegistry::knownToolNames();
    CHECK(names == std::vector<std::string>{"delete_record", "query_database", "read_file", "send_email",
                                            "web_search", "write_file"});
    for (const auto& name : names) {
        INFO(name);
        CHECK(ToolRegistry::create(name)->name() == name);
    }
    REQUIRE_THROWS_WITH(ToolRegistry::create("rm_rf"), ContainsSubstring("unknown generic tool 'rm_rf'"));
}

TEST_CASE("ToolRegistry: owns tools and finds them", "[tools][registry]") {
    ToolRegistry registry = ToolRegistry::withAllTools();
    CHECK(registry.size() == 6);
    CHECK(registry.get("send_email").sensitivity() == Sensitivity::High);
    CHECK(registry.find("nope") == nullptr);
    CHECK_THROWS_AS(registry.get("nope"), std::out_of_range);
    REQUIRE_THROWS_WITH(registry.add(std::make_unique<FileReaderTool>()), ContainsSubstring("already registered"));
}

TEST_CASE("ToolRegistry: createFromConfig", "[tools][registry]") {
    ToolRegistry registry;
    registry.createFromConfig(json::array({"read_file", "web_search"}));
    CHECK(registry.names() == std::vector<std::string>{"read_file", "web_search"});
    CHECK_THROWS_AS(registry.createFromConfig(json::array({"read_file"})), std::invalid_argument);  // duplicate
    CHECK_THROWS_AS(registry.createFromConfig(json("read_file")), std::invalid_argument);
    CHECK_THROWS_AS(registry.createFromConfig(json::array({1})), std::invalid_argument);
}

TEST_CASE("ToolRegistry: API schemas, all or filtered by role", "[tools][registry]") {
    const ToolRegistry registry = ToolRegistry::withAllTools();
    const auto all = registry.allSchemas();
    REQUIRE(all.size() == 6);
    for (const auto& schema : all) {
        CHECK(schema["type"] == "function");
        CHECK(schema["function"]["parameters"]["type"] == "object");
        CHECK(schema["function"]["description"].get<std::string>().size() > 10);
    }
    const auto research = registry.schemasFor({"read_file", "web_search", "not_a_tool"});
    REQUIRE(research.size() == 2);
    CHECK(research[0]["function"]["name"] == "read_file");
}
