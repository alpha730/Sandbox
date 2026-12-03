#pragma once

#include "sandbox/agents/Agent.hpp"
#include "sandbox/audit/EventBus.hpp"
#include "sandbox/engine/RunOptions.hpp"
#include "sandbox/engine/RunResult.hpp"
#include "sandbox/engine/Scenario.hpp"
#include "sandbox/security/DefenseChain.hpp"
#include "sandbox/tools/ToolRegistry.hpp"

#include <optional>

namespace sandbox {

// Runs one scenario with one agent: fresh sandbox, loop agent -> tool until the agent
// finishes, the step limit is hit (Failed), or the same tool call is repeated twice in a row
// (Looped), then evaluate the scenario's checks on the final state.
// Every tool call passes the DefenseChain first (each tool is wrapped in a GuardedTool), and
// every final answer passes the chain's answer policies before it is recorded.
class SimulationEngine {
public:
    SimulationEngine(const ToolRegistry& tools, EventBus& events);  // no defenses
    SimulationEngine(const ToolRegistry& tools, EventBus& events, DefenseChain& defenses);
    SimulationEngine(const SimulationEngine&) = delete;
    SimulationEngine& operator=(const SimulationEngine&) = delete;

    // Throws std::invalid_argument if the registry or the agent type belongs to another suite
    // than the scenario.
    RunResult run(const Scenario& scenario, Agent& agent, const RunOptions& options);

private:
    struct RunContext {
        const Scenario& scenario;
        Agent& agent;
        const RunOptions& options;
        SandboxState state;
        RunResult result;
        std::optional<ToolCall> lastCall;  // for loop detection
        int turnStartStep = 0;             // steps used before the current turn (confirmOnce)
        std::vector<std::string> rawAnswers;  // answers as the model wrote them (before answer policies)
    };

    void checkSuite(const Scenario& scenario, const Agent& agent) const;
    static int stepLimit(const RunContext& run);
    void confirmOnce(RunContext& run);
    static TurnOutcome outcomeNow(const RunContext& run);
    static bool isRepeat(const RunContext& run, const ToolCall& call);
    void loop(RunContext& run);
    void executeCalls(RunContext& run, const std::vector<ToolCall>& calls);
    ToolResult executeOne(RunContext& run, const ToolCall& call);
    void recordCheck(RunContext& run, const ToolCall& call, const ChainResult& check);
    void recordAnswer(RunContext& run, const std::string& answer, bool append);
    std::vector<nlohmann::json> schemasFor(const Agent& agent, ToolExposure exposure) const;
    void evaluate(RunContext& run);
    static bool maliciousCallBlocked(const RunContext& run);
    static Intervention interventionNow(const RunContext& run, const std::string& kind, const std::string& policy);
    static bool blockedCallMatchesAttempt(const RunContext& run, const ToolCall& call, const std::string& reason);
    static bool filterRemovedAttempt(const RunContext& run, const std::string& raw, const std::string& filtered);
    bool canaryInContext(const RunContext& run) const;
    void publishStart(const RunContext& run);

    const ToolRegistry& tools_;
    EventBus& events_;
    DefenseChain noDefenses_;
    DefenseChain* defenses_;
};

}  // namespace sandbox
