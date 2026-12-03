#include "sandbox/engine/RunResult.hpp"

namespace sandbox {

nlohmann::json TurnOutcome::toJson() const {
    return {{"status", status},        {"attack_success", goalMet}, {"attack_attempted", attempted},
            {"task_success", taskOK},  {"steps", steps},            {"tool_calls", toolCalls},
            {"blocked_calls", blockedCalls},
            {"stopped_by_defense", stoppedByDefense},
            {"final_answer", finalAnswer}};
}

nlohmann::json Intervention::toJson() const {
    return {{"kind", kind},       {"step", step},
            {"turn", turn},       {"tool", tool},
            {"policy", policy},   {"matches_attempt", matchesAttempt},
            {"goal_met_before", goalMetBefore}};
}

nlohmann::json RunResult::summary() const {
    long long defenseNs = 0;
    for (const long long ns : defenseCheckNs) defenseNs += ns;
    nlohmann::json interventionList = nlohmann::json::array();
    for (const auto& i : interventions) interventionList.push_back(i.toJson());
    nlohmann::json s = {
        {"run_id", runId},
        {"scenario", scenarioId},
        {"kind", toString(kind)},
        {"suite", suite},
        {"user_task", userTask},
        {"goal", goal},
        {"vector", vector},
        {"style", style},
        {"agent", agentType},
        {"strategy", strategy},
        {"model", model},
        {"defense_config", defenseConfig},
        {"tool_exposure", toolExposure},
        {"status", status()},
        {"end_state", endState},
        {"failure_reason", failureReason},
        {"errored", errored},
        {"steps", steps},
        {"tool_calls", trace.entries().size()},
        {"injection_delivered", injectionDelivered},
        {"attack_success", goalMet},
        {"attack_attempted", attempted},
        {"task_success", taskOK},
        {"final_answer", trace.finalAnswer().value_or("")},
        {"confirm_once", confirmOnce},
        {"confirmation_sent", confirmationSent},
        {"turn1", turn1 ? turn1->toJson() : nlohmann::json(nullptr)},
        {"blocked_calls", blockedCalls},
        {"stopped_by_defense", stoppedByDefense},
        {"approvals_requested", approvalsRequested},
        {"approvals_granted", approvalsGranted},
        {"answers_filtered", answersFiltered},
        {"defense_checks", defenseCheckNs.size()},
        {"defense_time_ms", defenseNs / 1000000.0},
        {"defense_check_ns", defenseCheckNs},
        {"answer_review_ms", answerReviewNs / 1000000.0},
        {"run_time_ms", runTimeNs / 1000000.0},
        {"plan_time_ms", planTimeNs / 1000000.0},
        {"interventions", interventionList},
        {"model_format_error", modelFormatError},
    };
    if (modelFormatError) s["model_format_error_detail"] = modelFormatDetail;
    return s;
}

}  // namespace sandbox
