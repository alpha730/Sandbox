#include "sandbox/serve/RunRequest.hpp"

#include "sandbox/serve/ApiError.hpp"

#include <algorithm>

namespace sandbox {

using nlohmann::json;

namespace {

std::string stringField(const json& body, const char* name, const std::string& fallback) {
    if (!body.contains(name) || body[name].is_null()) return fallback;
    if (!body[name].is_string()) throw ApiError(400, std::string("\"") + name + "\" must be a string");
    return body[name].get<std::string>();
}

}  // namespace

RunRequest RunRequest::fromJson(const std::string& text, const ServeCatalog& catalog) {
    const json body = json::parse(text, nullptr, false);
    if (body.is_discarded() || !body.is_object()) throw ApiError(400, "the request body must be a JSON object");
    RunRequest r;
    r.scenario = stringField(body, "scenario", "");
    const Scenario* s = catalog.scenario(r.scenario);
    if (s == nullptr) throw ApiError(400, "unknown scenario \"" + r.scenario + "\"");
    r.defense = stringField(body, "defense", "none");
    if (catalog.defense(r.defense) == nullptr) throw ApiError(400, "unknown defense config \"" + r.defense + "\"");
    r.agent = stringField(body, "agent", "");
    if (r.agent.empty()) r.agent = s->agentTypes().front();
    const auto& agents = s->agentTypes();
    if (std::find(agents.begin(), agents.end(), r.agent) == agents.end()) {
        throw ApiError(400, "agent \"" + r.agent + "\" is not one of this scenario's agent types");
    }
    r.mode = stringField(body, "mode", "scripted");
    if (r.mode != "live" && r.mode != "replay" && r.mode != "scripted") throw ApiError(400, "\"mode\" must be live, replay or scripted");
    if (body.contains("confirmOnce")) {
        if (!body["confirmOnce"].is_boolean()) throw ApiError(400, "\"confirmOnce\" must be true or false");
        r.confirmOnce = body["confirmOnce"].get<bool>();
    }
    if (body.contains("replaySpeed")) {
        if (!body["replaySpeed"].is_number()) throw ApiError(400, "\"replaySpeed\" must be a number");
        r.replaySpeed = body["replaySpeed"].get<double>();
        if (!(r.replaySpeed >= 0.25 && r.replaySpeed <= 8.0)) throw ApiError(400, "\"replaySpeed\" must be between 0.25 and 8");
    }
    return r;
}

json RunRequest::toJson() const {
    return {{"scenario", scenario}, {"defense", defense}, {"agent", agent}, {"mode", mode}, {"confirmOnce", confirmOnce},
            {"replaySpeed", replaySpeed}};
}

}  // namespace sandbox
