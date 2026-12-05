#pragma once

#include "sandbox/serve/ServeCatalog.hpp"

#include <nlohmann/json.hpp>

#include <string>

namespace sandbox {

// The body of POST /api/runs, validated against the catalog:
// {"scenario", "defense", "agent", "mode": "live"|"replay"|"scripted", "confirmOnce", "replaySpeed"}.
struct RunRequest {
    std::string scenario;
    std::string defense = "none";
    std::string agent;          // "" = the scenario's first agent type
    std::string mode = "scripted";
    bool confirmOnce = false;
    double replaySpeed = 1.0;   // 0.25 .. 8; the delay between steps is the base delay / speed

    // Throws ApiError(400) naming the bad field.
    static RunRequest fromJson(const std::string& body, const ServeCatalog& catalog);
    nlohmann::json toJson() const;
};

}  // namespace sandbox
