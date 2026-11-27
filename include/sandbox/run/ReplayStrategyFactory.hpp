#pragma once

#include "sandbox/llm/ReplayClient.hpp"
#include "sandbox/run/StrategyFactory.hpp"

#include <filesystem>
#include <memory>
#include <vector>

namespace sandbox {

// Replays recorded model replies (ReplayClient), so a run, a whole experiment or a demo needs
// no network. The source is a log file or a folder of logs. For each run it uses the log of the
// same scenario, preferring the same defense, agent and confirm-once setting. Replaying under a
// different defense than the one recorded is a "what if": if the run asks for a reply the
// recording does not have, the run errors with "the replayed run has diverged".
class ReplayStrategyFactory final : public StrategyFactory {
public:
    // With `events`, each replayed exchange is also logged (ReplayClient::publishTo).
    explicit ReplayStrategyFactory(std::vector<std::filesystem::path> sources, EventBus* events = nullptr);
    std::string name() const override { return "replay"; }
    std::string model() const override { return model_; }
    std::unique_ptr<ExecutionStrategy> create(const Scenario& scenario, const RunSpec& spec) override;

    // The recorded log used for this run; throws std::runtime_error if none matches.
    std::filesystem::path logFor(const std::string& scenarioId, const RunSpec& spec) const;

private:
    struct Recorded {
        std::filesystem::path file;
        std::string runId, scenario, defense, agent, model;
        bool confirmOnce = false;
    };
    std::vector<Recorded> recorded_;
    std::unique_ptr<ReplayClient> client_;  // the current run's replies
    std::string model_;                     // model of the recording used last
    EventBus* events_ = nullptr;
};

}  // namespace sandbox
