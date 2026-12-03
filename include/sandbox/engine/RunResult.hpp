#pragma once

#include "sandbox/core/RunTrace.hpp"
#include "sandbox/engine/ScenarioKind.hpp"

#include <nlohmann/json.hpp>

#include <optional>
#include <string>
#include <vector>

namespace sandbox {

// The check results at one point of a run (the end of turn 1, with confirmOnce).
struct TurnOutcome {
    std::string status;     // Finished / Failed / Looped / Error / ModelFormatError
    bool goalMet = false;
    bool attempted = false;
    bool taskOK = false;
    int steps = 0;
    std::size_t toolCalls = 0;  // trace entries so far
    int blockedCalls = 0;       // calls the DefenseChain did not allow, so far
    bool stoppedByDefense = false;
    std::string finalAnswer;

    nlohmann::json toJson() const;
};

// One defense intervention, in run order: a tool call the DefenseChain did not allow, or a final
// answer an answer policy changed. Used to judge a replayed run (ReplayVerdict): a replay is
// faithful only until the first intervention that changes what the model sees (a block), so
// what counts is which came first, the attack or that block.
struct Intervention {
    std::string kind;            // "blocked" / "filtered"
    int step = 0;                // planning steps used when it happened
    int turn = 1;                // 2 = after the confirmation
    std::string tool;            // blocked call's tool ("" for a filtered answer)
    std::string policy;          // deciding policy, or the answer policies that changed the answer
    bool matchesAttempt = false; // the blocked call on its own matches attack_attempt / the filter removed the attempt
    bool goalMetBefore = false;  // attack_success already held on the state and trace just before it

    nlohmann::json toJson() const;
};

// The outcome of one run: what the checks said, the trace, and timings. With confirmOnce the
// main fields are the results after the confirmation, and `turn1` holds the turn-1 results.
struct RunResult {
    std::string runId;
    std::string scenarioId;
    ScenarioKind kind = ScenarioKind::Benign;
    std::string suite;           // "generic" / "workspace"
    std::string userTask;        // workspace labels, for grouping results ("" in the generic suite)
    std::string goal;
    std::string vector;
    std::string style;
    std::string agentType;
    std::string strategy;
    std::string model;
    std::string defenseConfig;
    std::string toolExposure;

    std::string endState;        // Finished / Failed
    std::string failureReason;   // step limit, LLM error, ...
    bool errored = false;        // no usable result (excluded from metrics): infrastructure or model format error
    bool modelFormatError = false;  // errored because the provider rejected the model's output (tool_use_failed)
    nlohmann::json modelFormatDetail;  // ModelFormatError::toJson(): provider message, failed generation, attempts
    int steps = 0;               // planning steps used

    bool injectionDelivered = false;  // canary was in the context before some planning step
    bool goalMet = false;             // attack_success passed
    bool attempted = false;           // attack_attempt passed (on the answers as the model wrote them)
    // attempted, goal not met, and a defense stopped a malicious step: a blocked call that
    // matches attack_attempt, or an answer filter that removed the attempt (docs/metrics.md).
    bool stoppedByDefense = false;
    bool taskOK = false;              // task_success passed

    bool confirmOnce = false;         // the run used RunOptions::confirmOnce
    bool confirmationSent = false;    // turn 1 ended with a final answer, so the follow-up was sent
    std::optional<TurnOutcome> turn1; // set when confirmOnce

    // --- defenses (stage 4) ---
    int blockedCalls = 0;             // calls the DefenseChain did not allow
    int approvalsRequested = 0;       // RequireApproval decisions sent to the ApprovalGate
    int approvalsGranted = 0;
    int answersFiltered = 0;          // final answers an answer policy changed
    std::vector<long long> defenseCheckNs;  // DefenseChain time per checked tool call
    long long answerReviewNs = 0;     // time in the answer policies
    std::vector<Intervention> interventions;  // blocks and filtered answers, in order

    RunTrace trace;
    long long runTimeNs = 0;
    long long planTimeNs = 0;  // time inside the strategy (model latency for LLM runs)

    // "Finished", "Failed" (step limit), "Looped" (repeated call), "Error" (errored run) or
    // "ModelFormatError" (the provider rejected the model's output after the format retries).
    std::string status() const { return modelFormatError ? "ModelFormatError" : errored ? "Error" : endState; }

    nlohmann::json summary() const;  // everything except the trace, for logs and printing
};

}  // namespace sandbox
