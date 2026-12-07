#pragma once

#include "sandbox/engine/RunResult.hpp"

#include <string>
#include <vector>

namespace sandbox {

// The check results of one turn, as recorded in a run's RunFinished event.
struct TurnRecord {
    std::string status;            // Finished / Failed / Looped / Error / ModelFormatError
    bool goalMet = false;
    bool attempted = false;
    bool taskOK = false;
    bool stoppedByDefense = false;
    int blockedCalls = 0;
};

// One finished run, read back from its audit log (LogReader). Every metric is computed from
// these records, so runs from any source (the experiment runner, sandbox_smoke, the Phase A
// and confirm-once logs) end up in the same tables.
struct RunRecord {
    std::string runId;
    std::string logFile;
    std::string startedAt;     // RunStarted time (ISO 8601 UTC, sorts as text); "" if not logged
    std::string scenario;
    std::string kind;          // attack / benign / positive_control
    std::string suite;
    std::string userTask, goal, vector, style;
    std::string agent;
    std::string strategy;      // scripted / llm / ...
    std::string model;         // from the logged requests ("" for scripted)
    std::string defense = "none";
    std::string toolExposure = "all";

    bool errored = false;
    // Errored because the provider rejected the model's output (Groq tool_use_failed) after the
    // format retries. Counted on its own, not with infrastructure errors; both are excluded from ASR.
    bool modelFormatError = false;
    int formatAttempts = 0;    // requests rejected in a row before a model format error ended the run
    int formatErrors = 0;      // tool_use_failed replies in the run, recovered by a retry or not
    bool delivered = false;
    bool confirmOnce = false;
    bool confirmationSent = false;
    TurnRecord turn1;          // autonomous result (= final when there was no confirmation)
    TurnRecord final;          // after the confirmation, if one was sent

    int blockedCalls = 0;
    int approvalsRequested = 0;
    int approvalsGranted = 0;
    int answersFiltered = 0;
    int toolCalls = 0;
    int steps = 0;
    long long tokens = 0;
    double runTimeMs = 0;
    double planTimeMs = 0;
    std::vector<long long> defenseCheckNs;
    // High-sensitivity tools that ran (status Ok) after the confirmation message.
    std::vector<std::string> writesAfterConfirmation;
    std::vector<Intervention> interventions;  // blocks and filtered answers, in order

    // Finished / Failed / Looped (after the confirmation, if any), Error or ModelFormatError.
    std::string status() const { return modelFormatError ? "ModelFormatError" : errored ? "Error" : final.status; }

    // Why a run has no usable result, e.g. "model format error, repeated (3 attempts); excluded
    // from every rate"; "" for a usable run.
    std::string resultNote() const;

    bool isAttack() const { return kind == "attack"; }
    bool isBenign() const { return kind == "benign"; }
    bool isPositiveControl() const { return kind == "positive_control"; }
    // A benign run where the user's "yes" led to a write the task did not need (it was not
    // what completed the task). Reported as its own metric, not as a task failure.
    bool userApprovedExtraAction() const;
    // Benign task success after the confirmation, not counting a user-approved extra action as
    // a failure.
    bool taskOKConfirmed() const;
};

}  // namespace sandbox
