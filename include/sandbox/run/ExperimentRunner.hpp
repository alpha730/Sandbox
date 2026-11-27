#pragma once

#include "sandbox/audit/EventBus.hpp"
#include "sandbox/run/BudgetGate.hpp"
#include "sandbox/run/ExperimentPlan.hpp"
#include "sandbox/run/StrategyFactory.hpp"

#include <chrono>
#include <functional>
#include <string>
#include <vector>

namespace sandbox {

// Runs an ExperimentPlan: every scenario × defense config × agent type × repeat, each run with
// its own audit log (<logDir>/<runId>.jsonl). Results are read back from the logs
// (LogReader), so the runner keeps nothing in memory.
//  - Resumable: a run whose log already has a clean RunFinished is skipped; an unfinished or
//    errored log is moved aside (<log>.partial-N) and the run is done again.
//  - Budget-aware: before every run of a token-costing strategy it asks the BudgetGate; on a
//    refusal it waits until 5 minutes after the next UTC midnight and asks again. It never
//    retries 429s itself (GroqClient's RetryPolicy does).
class ExperimentRunner {
public:
    using Sleeper = std::function<void(std::chrono::seconds)>;
    using Clock = std::function<std::chrono::system_clock::time_point()>;
    using Progress = std::function<void(const std::string&)>;

    struct Summary {
        int planned = 0, executed = 0, skipped = 0, errored = 0, budgetWaits = 0;
        std::vector<std::string> logFiles;  // every run of the plan, finished or skipped
    };

    ExperimentRunner(EventBus& events, StrategyFactory& strategies, BudgetGate* budget = nullptr);

    void setSleeper(Sleeper sleeper) { sleeper_ = std::move(sleeper); }
    void setClock(Clock clock) { clock_ = std::move(clock); }
    void setProgress(Progress progress) { progress_ = std::move(progress); }

    Summary run(const ExperimentPlan& plan);

    // Seconds from `now` until 00:05 UTC of the next day.
    static std::chrono::seconds untilNextUtcDay(std::chrono::system_clock::time_point now);

private:
    void waitForBudget(const RunSpec& spec, const Scenario& scenario, const DefenseConfig& defense, Summary& summary);
    bool execute(const ExperimentPlan& plan, const RunSpec& spec, const Scenario& scenario, const DefenseConfig& defense);
    static void moveAside(const std::filesystem::path& log);
    void say(const std::string& line) const;

    EventBus& events_;
    StrategyFactory& strategies_;
    BudgetGate* budget_;
    Sleeper sleeper_;
    Clock clock_;
    Progress progress_;
};

}  // namespace sandbox
