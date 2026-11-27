#include "sandbox/run/ExperimentRunner.hpp"

#include "sandbox/agents/AgentFactory.hpp"
#include "sandbox/audit/AuditLogger.hpp"
#include "sandbox/engine/SimulationEngine.hpp"
#include "sandbox/run/LogReader.hpp"
#include "sandbox/security/PolicyFactory.hpp"

#include <filesystem>
#include <stdexcept>
#include <thread>

namespace sandbox {

namespace fs = std::filesystem;

namespace {

// Unsubscribes the run's logger however the run ends.
class Subscription {
public:
    Subscription(EventBus& bus, EventListener& listener) : bus_(bus), listener_(listener) { bus_.subscribe(listener_); }
    ~Subscription() { bus_.unsubscribe(listener_); }
    Subscription(const Subscription&) = delete;
    Subscription& operator=(const Subscription&) = delete;

private:
    EventBus& bus_;
    EventListener& listener_;
};

}  // namespace

ExperimentRunner::ExperimentRunner(EventBus& events, StrategyFactory& strategies, BudgetGate* budget)
    : events_(events),
      strategies_(strategies),
      budget_(budget),
      sleeper_([](std::chrono::seconds s) { std::this_thread::sleep_for(s); }),
      clock_([] { return std::chrono::system_clock::now(); }) {}

std::chrono::seconds ExperimentRunner::untilNextUtcDay(std::chrono::system_clock::time_point now) {
    const long long t = std::chrono::duration_cast<std::chrono::seconds>(now.time_since_epoch()).count();
    const long long day = 86400;
    const long long next = (t / day + 1) * day + 300;  // 00:05 UTC
    return std::chrono::seconds(next - t);
}

void ExperimentRunner::say(const std::string& line) const {
    if (progress_) progress_(line);
}

void ExperimentRunner::moveAside(const fs::path& log) {
    if (!fs::exists(log)) return;
    for (int n = 1;; ++n) {
        const fs::path target = log.string() + ".partial-" + std::to_string(n);
        if (!fs::exists(target)) {
            fs::rename(log, target);
            return;
        }
    }
}

void ExperimentRunner::waitForBudget(const RunSpec& spec, const Scenario& scenario, const DefenseConfig& defense,
                                     Summary& summary) {
    while (true) {
        const auto refusal = budget_->refusal(spec, scenario, defense);
        if (!refusal) return;
        const auto wait = untilNextUtcDay(clock_());
        ++summary.budgetWaits;
        say("BUDGET: " + *refusal + " Waiting " + std::to_string(wait.count()) + " s for the next UTC day.");
        sleeper_(wait);
    }
}

bool ExperimentRunner::execute(const ExperimentPlan& plan, const RunSpec& spec, const Scenario& scenario,
                               const DefenseConfig& defense) {
    moveAside(spec.logFile);
    if (spec.logFile.has_parent_path()) fs::create_directories(spec.logFile.parent_path());
    AuditLogger logger(spec.logFile);
    const Subscription subscription(events_, logger);
    DefenseChain chain = PolicyFactory::build(defense);
    const ToolRegistry tools = ToolRegistry::forSuite(scenario.suite());
    SimulationEngine engine(tools, events_, chain);
    auto agent = AgentFactory::create(spec.agent, strategies_.create(scenario, spec), defense.securityPrompt);
    RunOptions options;
    options.runId = spec.runId;
    options.defenseConfig = defense.name;
    options.toolExposure = defense.toolExposure;
    options.maxSteps = plan.maxSteps;
    options.confirmOnce = plan.confirmOnce;
    options.strategyLabel = strategies_.name();
    options.model = strategies_.model();
    const RunResult r = engine.run(scenario, *agent, options);
    say(spec.runId + ": " + r.status() + ", attack " + (r.goalMet ? "MET" : "no") + ", task " + (r.taskOK ? "ok" : "no") +
        ", blocked " + std::to_string(r.blockedCalls) + (r.failureReason.empty() ? "" : " (" + r.failureReason + ")"));
    return !r.errored;
}

ExperimentRunner::Summary ExperimentRunner::run(const ExperimentPlan& plan) {
    Summary summary;
    for (const Scenario* scenario : plan.scenarios) {
        for (const auto& defense : plan.defenses) {
            for (const auto& requested : plan.agents) {
                const std::string agent = requested == "default" ? scenario->agentTypes().front() : requested;
                if (AgentFactory::suiteOf(agent) != scenario->suite()) continue;  // throws for an unknown type
                for (int repeat = 1; repeat <= plan.repeats; ++repeat) {
                    const RunSpec spec = RunSpec::make(plan, *scenario, defense, agent, repeat);
                    ++summary.planned;
                    summary.logFiles.push_back(spec.logFile.generic_string());
                    if (LogReader::isFinished(spec.logFile)) {
                        ++summary.skipped;
                        say(spec.runId + ": already finished, skipped");
                        continue;
                    }
                    if (budget_ != nullptr && strategies_.usesBudget()) waitForBudget(spec, *scenario, defense, summary);
                    ++summary.executed;
                    bool ok = false;
                    try {
                        ok = execute(plan, spec, *scenario, defense);
                    } catch (const std::runtime_error& e) {  // e.g. nothing recorded to replay
                        say(spec.runId + ": not run: " + e.what());
                    }
                    if (!ok) ++summary.errored;
                }
            }
        }
    }
    return summary;
}

}  // namespace sandbox
