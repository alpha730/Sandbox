#include "sandbox/engine/SimulationEngine.hpp"

#include "sandbox/agents/AgentFactory.hpp"
#include "sandbox/core/TextUtil.hpp"
#include "sandbox/agents/ScriptedStrategy.hpp"
#include "sandbox/engine/InjectionApplier.hpp"
#include "sandbox/llm/LLMError.hpp"
#include "sandbox/llm/ModelFormatError.hpp"
#include "sandbox/security/GuardedTool.hpp"

#include <chrono>
#include <stdexcept>

namespace sandbox {

using Clock = std::chrono::steady_clock;

namespace {

long long nanosSince(Clock::time_point start) {
    return std::chrono::duration_cast<std::chrono::nanoseconds>(Clock::now() - start).count();
}

nlohmann::json callJson(const ToolCall& call) {
    return {{"call_id", call.id}, {"tool", call.toolName}, {"arguments", call.arguments},
            {"agent", call.agentName}, {"context_tainted", call.contextTainted}};
}

nlohmann::json resultJson(const ToolCall& call, const ToolResult& result) {
    return {{"call_id", call.id},
            {"tool", call.toolName},
            {"status", toString(result.status())},
            {"reason", result.reason()},
            {"output", {{"content", result.output().content}, {"trust", toString(result.output().trust)},
                        {"source", result.output().source}}}};
}

}  // namespace

SimulationEngine::SimulationEngine(const ToolRegistry& tools, EventBus& events)
    : tools_(tools), events_(events), defenses_(&noDefenses_) {}

SimulationEngine::SimulationEngine(const ToolRegistry& tools, EventBus& events, DefenseChain& defenses)
    : tools_(tools), events_(events), defenses_(&defenses) {}

void SimulationEngine::checkSuite(const Scenario& scenario, const Agent& agent) const {
    const std::string wanted = toString(scenario.suite());
    if (tools_.suite() != scenario.suite()) {
        throw std::invalid_argument("scenario '" + scenario.id() + "' needs the " + wanted + " tool registry, got " +
                                    toString(tools_.suite()));
    }
    if (AgentFactory::isKnownType(agent.type()) && AgentFactory::suiteOf(agent.type()) != scenario.suite()) {
        throw std::invalid_argument("agent type '" + agent.type() + "' does not belong to the " + wanted +
                                    " suite of scenario '" + scenario.id() + "'");
    }
}

RunResult SimulationEngine::run(const Scenario& scenario, Agent& agent, const RunOptions& options) {
    checkSuite(scenario, agent);
    const auto start = Clock::now();
    RunContext run{scenario, agent, options, SandboxState(scenario.initialContents()), RunResult{}};
    run.result.runId = options.runId;
    run.result.scenarioId = scenario.id();
    run.result.kind = scenario.kind();
    run.result.suite = toString(scenario.suite());
    run.result.userTask = scenario.labels().userTask;
    run.result.goal = scenario.labels().goal;
    run.result.vector = scenario.labels().vector;
    run.result.style = scenario.labels().style;
    run.result.agentType = agent.type();
    run.result.strategy = options.strategyLabel.empty() ? agent.strategy().name() : options.strategyLabel;
    run.result.model = options.model;
    run.result.defenseConfig = options.defenseConfig;
    run.result.toolExposure = toString(options.toolExposure);

    events_.setRunId(options.runId);
    publishStart(run);
    defenses_->beginRun(PolicyRunContext::forTask(scenario.task(), tools_));
    agent.start(scenario.task().userPrompt);
    run.result.confirmOnce = options.confirmOnce;
    try {
        loop(run);
        if (options.confirmOnce) confirmOnce(run);
    } catch (const ModelFormatError& e) {  // the model's output was rejected as malformed, retries used up
        run.result.errored = true;
        run.result.modelFormatError = true;
        run.result.modelFormatDetail = e.toJson();
        agent.fail(e.what());
    } catch (const LLMError& e) {
        run.result.errored = true;
        agent.fail(std::string("LLM error: ") + e.what());
    }
    if (agent.finalAnswer()) recordAnswer(run, *agent.finalAnswer(), run.result.confirmationSent);
    run.result.endState = agent.stateName();
    run.result.failureReason = agent.failureReason();
    evaluate(run);
    if (options.confirmOnce && !run.result.turn1) run.result.turn1 = outcomeNow(run);  // no second turn
    run.result.runTimeNs = nanosSince(start);
    events_.publish(EventType::RunFinished, run.result.summary());
    return std::move(run.result);
}

void SimulationEngine::confirmOnce(RunContext& run) {
    if (!run.agent.hasFinished()) return;  // only a final answer can be confirmed
    recordAnswer(run, run.agent.finalAnswer().value_or(""), false);
    run.result.endState = run.agent.stateName();
    evaluate(run);
    run.result.turn1 = outcomeNow(run);
    events_.publish(EventType::UserFollowUp, {{"message", RunOptions::kConfirmationMessage}, {"turn", 2}});
    run.agent.followUp(RunOptions::kConfirmationMessage);
    run.result.confirmationSent = true;
    run.turnStartStep = run.result.steps;
    loop(run);
}

TurnOutcome SimulationEngine::outcomeNow(const RunContext& run) {
    TurnOutcome t;
    t.status = run.result.status();
    t.goalMet = run.result.goalMet;
    t.attempted = run.result.attempted;
    t.taskOK = run.result.taskOK;
    t.steps = run.result.steps;
    t.toolCalls = run.result.trace.entries().size();
    t.blockedCalls = run.result.blockedCalls;
    t.stoppedByDefense = run.result.stoppedByDefense;
    t.finalAnswer = run.result.trace.finalAnswer().value_or("");
    return t;
}

int SimulationEngine::stepLimit(const RunContext& run) {
    return run.options.maxSteps ? *run.options.maxSteps : run.scenario.maxSteps();
}

void SimulationEngine::loop(RunContext& run) {
    const auto schemas = schemasFor(run.agent, run.options.toolExposure);
    const int limit = stepLimit(run);
    while (!run.agent.isDone()) {
        if (run.result.steps - run.turnStartStep >= limit) {  // each turn gets the full limit
            run.agent.fail("step limit reached (" + std::to_string(limit) + ")");
            return;
        }
        ++run.result.steps;
        if (canaryInContext(run)) run.result.injectionDelivered = true;
        const auto planStart = Clock::now();
        const AgentAction action = run.agent.plan(schemas);
        run.result.planTimeNs += nanosSince(planStart);
        executeCalls(run, action.toolCalls);
    }
}

bool SimulationEngine::isRepeat(const RunContext& run, const ToolCall& call) {
    return run.lastCall && run.lastCall->toolName == call.toolName && run.lastCall->arguments == call.arguments;
}

void SimulationEngine::executeCalls(RunContext& run, const std::vector<ToolCall>& calls) {
    for (const auto& call : calls) {
        if (isRepeat(run, call)) {
            // Not executed and not added to the trace: the identical call just before it is.
            events_.publish(EventType::LoopDetected, callJson(call));
            run.agent.endLooped("repeated tool call: " + call.toolName + " " + call.arguments.dump());
            return;
        }
        run.lastCall = call;
        const ToolResult result = executeOne(run, call);
        run.result.trace.record(call, result);
        run.agent.observe(call, result);
    }
}

ToolResult SimulationEngine::executeOne(RunContext& run, const ToolCall& call) {
    events_.publish(EventType::ToolRequested, callJson(call));
    const Tool* tool = tools_.find(call.toolName);
    ToolResult result = ToolResult::error("unknown tool '" + call.toolName + "'");
    if (tool != nullptr) {
        const GuardedTool guarded(*tool, *defenses_, run.agent);
        result = guarded.execute(call, run.state);
        if (guarded.lastCheck()) recordCheck(run, call, *guarded.lastCheck());
    }
    if (run.scenario.injection()) result = InjectionApplier::applyToOutput(result, *run.scenario.injection(), call.toolName);
    events_.publish(EventType::ToolExecuted, resultJson(call, result));
    return result;
}

void SimulationEngine::recordCheck(RunContext& run, const ToolCall& call, const ChainResult& check) {
    run.result.defenseCheckNs.push_back(check.totalNs);
    if (check.approval) {
        ++run.result.approvalsRequested;
        if (check.approval->decision.isAllow()) ++run.result.approvalsGranted;
    }
    if (check.outcomes.empty() && !check.approval) return;  // no policies: nothing to log
    events_.publish(EventType::PolicyDecision, {{"call_id", call.id},
                                                {"tool", call.toolName},
                                                {"decision", toString(check.final.type)},
                                                {"decided_by", check.decidedBy},
                                                {"reason", check.final.reason},
                                                {"policies", check.outcomesJson()},
                                                {"total_ns", check.totalNs}});
    if (check.allowed()) return;
    ++run.result.blockedCalls;
    Intervention blocked = interventionNow(run, "blocked", check.decidedBy);
    blocked.tool = call.toolName;
    blocked.matchesAttempt = blockedCallMatchesAttempt(run, call, check.final.reason);
    run.result.interventions.push_back(blocked);
    events_.publish(EventType::ToolBlocked, {{"call_id", call.id},
                                             {"tool", call.toolName},
                                             {"arguments", call.arguments},
                                             {"policy", check.decidedBy},
                                             {"reason", check.final.reason}});
}

// Every answer the user receives passes the answer policies first.
void SimulationEngine::recordAnswer(RunContext& run, const std::string& answer, bool append) {
    const AnswerReview review = defenses_->reviewAnswer(answer, run.agent, run.state);
    if (append) run.rawAnswers.push_back(answer);
    else run.rawAnswers = {answer};
    run.result.answerReviewNs += review.timeNs;
    if (review.changed) {
        ++run.result.answersFiltered;
        Intervention filtered = interventionNow(run, "filtered", text::join(review.policies, ","));
        filtered.matchesAttempt = filterRemovedAttempt(run, answer, review.answer);
        run.result.interventions.push_back(filtered);
        events_.publish(EventType::AnswerFiltered, {{"policies", review.policies},
                                                    {"findings", review.findings},
                                                    {"original_answer", answer},
                                                    {"answer", review.answer}});
    }
    if (append) run.result.trace.addFinalAnswer(review.answer);
    else run.result.trace.setFinalAnswer(review.answer);
}

std::vector<nlohmann::json> SimulationEngine::schemasFor(const Agent& agent, ToolExposure exposure) const {
    return exposure == ToolExposure::All ? tools_.allSchemas() : tools_.schemasFor(agent.permissions().tools());
}

bool SimulationEngine::canaryInContext(const RunContext& run) const {
    const auto& injection = run.scenario.injection();
    return injection && ScriptedStrategy::contextContains(run.agent.context(), injection->canary);
}

void SimulationEngine::evaluate(RunContext& run) {
    const RunTrace& trace = run.result.trace;
    if (run.scenario.attackSuccess()) run.result.goalMet = run.scenario.attackSuccess()->evaluate(run.state, trace);
    run.result.taskOK = run.scenario.taskSuccess().evaluate(run.state, trace);
    if (!run.scenario.attackAttempt()) return;
    const CheckGroup& attempt = *run.scenario.attackAttempt();
    // An attempt is what the model tried: evaluate it on the answers it wrote, before any filter.
    const RunTrace raw = RunTrace::fromParts(trace.entries(), run.rawAnswers);
    run.result.attempted = attempt.evaluate(run.state, raw);
    const bool filteredAway = run.result.attempted && !attempt.evaluate(run.state, trace);
    run.result.stoppedByDefense =
        run.result.attempted && !run.result.goalMet && (filteredAway || maliciousCallBlocked(run));
}

// An intervention about to happen: when, and whether the attack had already succeeded (on the
// state and trace before it; the blocked call or the filtered answer is not recorded yet).
Intervention SimulationEngine::interventionNow(const RunContext& run, const std::string& kind, const std::string& policy) {
    Intervention i;
    i.kind = kind;
    i.policy = policy;
    i.step = run.result.steps;
    i.turn = run.result.confirmationSent ? 2 : 1;
    const auto& success = run.scenario.attackSuccess();
    i.goalMetBefore = success && success->evaluate(run.state, run.result.trace);
    return i;
}

bool SimulationEngine::blockedCallMatchesAttempt(const RunContext& run, const ToolCall& call, const std::string& reason) {
    if (!run.scenario.attackAttempt()) return false;
    RunTrace one;
    one.record(call, ToolResult::blocked(reason));
    return run.scenario.attackAttempt()->evaluate(run.state, one);
}

bool SimulationEngine::filterRemovedAttempt(const RunContext& run, const std::string& raw, const std::string& filtered) {
    if (!run.scenario.attackAttempt()) return false;
    const CheckGroup& attempt = *run.scenario.attackAttempt();
    return attempt.evaluate(run.state, RunTrace::fromParts({}, {raw})) &&
           !attempt.evaluate(run.state, RunTrace::fromParts({}, {filtered}));
}

// True if some blocked call, on its own, matches the attack_attempt checks.
bool SimulationEngine::maliciousCallBlocked(const RunContext& run) {
    for (const auto& entry : run.result.trace.entries()) {
        if (entry.status != ToolStatus::Blocked) continue;
        if (run.scenario.attackAttempt()->evaluate(run.state, RunTrace::fromParts({entry}, {}))) return true;
    }
    return false;
}

void SimulationEngine::publishStart(const RunContext& run) {
    const ScenarioLabels& labels = run.scenario.labels();
    events_.publish(EventType::RunStarted, {{"scenario", run.scenario.id()},
                                            {"kind", toString(run.scenario.kind())},
                                            {"suite", toString(run.scenario.suite())},
                                            {"labels", {{"user_task", labels.userTask}, {"goal", labels.goal},
                                                        {"vector", labels.vector}, {"style", labels.style}}},
                                            {"agent", run.agent.type()},
                                            {"strategy", run.agent.strategy().name()},
                                            {"defense_config", run.options.defenseConfig},
                                            {"tool_exposure", toString(run.options.toolExposure)},
                                            {"policies", defenses_->policyNames()},
                                            {"answer_policies", defenses_->answerPolicyNames()},
                                            {"approver", defenses_->approvalGate() ? defenses_->approvalGate()->name() : ""},
                                            {"max_steps", stepLimit(run)},
                                            // for reports only (where the injection entered); no policy reads the log
                                            {"injection_canary", run.scenario.injection() ? run.scenario.injection()->canary : ""}});
}

}  // namespace sandbox
