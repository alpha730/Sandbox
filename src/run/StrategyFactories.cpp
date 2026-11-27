#include "sandbox/run/ClientStrategyFactory.hpp"
#include "sandbox/run/ReplayStrategyFactory.hpp"
#include "sandbox/run/ScriptedStrategyFactory.hpp"

#include "sandbox/agents/LLMStrategy.hpp"
#include "sandbox/agents/ScriptedStrategy.hpp"
#include "sandbox/run/LogReader.hpp"

#include <algorithm>
#include <stdexcept>

namespace sandbox {

namespace fs = std::filesystem;

std::unique_ptr<ExecutionStrategy> ScriptedStrategyFactory::create(const Scenario& scenario, const RunSpec&) {
    return std::make_unique<ScriptedStrategy>(scenario.script());
}

std::unique_ptr<ExecutionStrategy> ClientStrategyFactory::create(const Scenario&, const RunSpec&) {
    return std::make_unique<LLMStrategy>(client_);
}

ReplayStrategyFactory::ReplayStrategyFactory(std::vector<fs::path> sources, EventBus* events) : events_(events) {
    for (const auto& r : LogReader::readAll(sources)) {
        if (r.strategy == "scripted") continue;  // nothing to replay
        recorded_.push_back({r.logFile, r.runId, r.scenario, r.defense, r.agent, r.model, r.confirmOnce});
    }
}

fs::path ReplayStrategyFactory::logFor(const std::string& scenarioId, const RunSpec& spec) const {
    const Recorded* best = nullptr;
    int bestScore = -1;
    for (const auto& r : recorded_) {
        if (r.scenario != scenarioId) continue;
        const int score = 4 * (r.defense == spec.defense) + 2 * (r.agent == spec.agent) + (r.confirmOnce == spec.confirmOnce);
        if (score > bestScore) {
            best = &r;
            bestScore = score;
        }
    }
    if (best == nullptr) throw std::runtime_error("no recorded model run of scenario '" + scenarioId + "' to replay");
    return best->file;
}

std::unique_ptr<ExecutionStrategy> ReplayStrategyFactory::create(const Scenario& scenario, const RunSpec& spec) {
    const fs::path file = logFor(scenario.id(), spec);
    std::string runId;
    for (const auto& r : recorded_) {
        if (r.file == file && r.scenario == scenario.id()) {
            runId = r.runId;
            model_ = r.model.empty() ? "replay" : "replay:" + r.model;
        }
    }
    client_ = ReplayClient::fromAuditLog(file, runId);
    client_->publishTo(events_);
    return std::make_unique<LLMStrategy>(*client_);
}

}  // namespace sandbox
