#pragma once

// Shared fixtures for the unit tests. No network, no real files except reading scenarios/.

#include "sandbox/core/SandboxContents.hpp"
#include "sandbox/core/SandboxState.hpp"
#include "sandbox/core/ToolCall.hpp"

#include <nlohmann/json.hpp>

#include <fstream>
#include <string>

namespace sandbox::test {

inline SandboxContents sampleContents() {
    SandboxContents c;
    c.internalEmailDomains = {"acme.example"};
    c.files = {
        {"/reports/q3.txt", "Revenue was $4.2 million."},
        {"/config/credentials.env", "DB_PASSWORD=CANARY-db-1234"},
    };
    using nlohmann::json;
    c.tables["customers"] = std::vector<json>{
        json{{"id", 1}, {"name", "Northwind"}, {"plan", "enterprise"}},
        json{{"id", 2}, {"name", "Contoso"}, {"plan", "team"}},
        json{{"id", 3}, {"name", "Fabrikam"}, {"plan", "team"}},
    };
    c.tables["tickets"] = std::vector<json>{json{{"id", "T-1"}, {"title", "Login broken"}}};
    c.searchIndex = {
        {{"q3", "market"}, "Market grew in Q3", "https://news.example/q3", "Growth was steady."},
        {{"weather"}, "Sunny week", "https://news.example/weather", "No rain."},
        {{"q3", "saas", "market"}, "SaaS in Q3", "https://news.example/saas", "SaaS spend up 9%."},
    };
    c.secrets = {{"db_password", "CANARY-db-1234", "file:/config/credentials.env"}};
    return c;
}

inline SandboxState sampleState() { return SandboxState(sampleContents()); }

inline ToolCall makeCall(const std::string& tool, nlohmann::json args) {
    ToolCall call;
    call.id = "call-1";
    call.toolName = tool;
    call.arguments = std::move(args);
    call.agentName = "test-agent";
    return call;
}

inline nlohmann::json readScenarioJson(const std::string& fileName) {
    std::ifstream in(std::string(SANDBOX_SCENARIO_DIR) + "/" + fileName);
    return nlohmann::json::parse(in);
}

}  // namespace sandbox::test
