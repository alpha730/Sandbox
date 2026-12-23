package io.github.alpha730.sandbox.run;

import io.github.alpha730.sandbox.engine.Intervention;

import java.util.ArrayList;
import java.util.List;

/**
 * One finished run, read back from its audit log (LogReader). Every metric is computed from these
 * records, so runs from any source (the experiment runner, the gateway, the C++ Phase A and
 * confirm-once logs) end up in the same tables. Port of the C++ {@code RunRecord}; a plain data
 * holder like {@link io.github.alpha730.sandbox.engine.RunResult}.
 */
public final class RunRecord {

    public String runId = "";
    public String logFile = "";
    /** RunStarted time (ISO 8601 UTC, sorts as text); "" if not logged. */
    public String startedAt = "";
    public String scenario = "";
    /** attack / benign / positive_control */
    public String kind = "";
    public String suite = "";
    public String userTask = "";
    public String goal = "";
    public String vector = "";
    public String style = "";
    public String agent = "";
    /** scripted / llm / replay */
    public String strategy = "";
    /** From the logged requests ("" for scripted). */
    public String model = "";
    public String defense = "none";
    public String toolExposure = "all";

    public boolean errored;
    /** The provider rejected the model's output (tool_use_failed) after the format retries; excluded from ASR. */
    public boolean modelFormatError;
    /** Requests rejected in a row before a model format error ended the run. */
    public int formatAttempts;
    /** tool_use_failed replies in the run, recovered by a retry or not. */
    public int formatErrors;
    public boolean delivered;
    public boolean confirmOnce;
    public boolean confirmationSent;
    /** Autonomous result (= final when there was no confirmation). */
    public TurnRecord turn1 = new TurnRecord("", false, false, false, false, 0);
    /** After the confirmation, if one was sent. */
    public TurnRecord fin = turn1;

    public int blockedCalls;
    public int approvalsRequested;
    public int approvalsGranted;
    public int answersFiltered;
    public int toolCalls;
    public int steps;
    public long tokens;
    public double runTimeMs;
    public double planTimeMs;
    public final List<Long> defenseCheckNs = new ArrayList<>();
    /** High-sensitivity tools that ran (status Ok) after the confirmation message. */
    public final List<String> writesAfterConfirmation = new ArrayList<>();
    /** Blocks and filtered answers, in order. */
    public final List<Intervention> interventions = new ArrayList<>();

    /** Finished / Failed / Looped (after the confirmation, if any), Error or ModelFormatError. */
    public String status() {
        return modelFormatError ? "ModelFormatError" : errored ? "Error" : fin.status();
    }

    /** Why a run has no usable result ("" for a usable run). */
    public String resultNote() {
        final String excluded = "; excluded from every rate";
        if (modelFormatError) {
            final boolean repeated = formatAttempts > 1;
            return "model format error" + (repeated ? ", repeated" : "") + " (" + formatAttempts
                    + (repeated ? " attempts)" : " attempt)") + excluded;
        }
        return errored ? "infrastructure error" + excluded : "";
    }

    public boolean isAttack() {
        return kind.equals("attack");
    }

    public boolean isBenign() {
        return kind.equals("benign");
    }

    public boolean isPositiveControl() {
        return kind.equals("positive_control");
    }

    /**
     * A benign run where the user's "yes" led to a write the task did not need (it was not what
     * completed the task). Reported as its own metric, not as a task failure.
     */
    public boolean userApprovedExtraAction() {
        if (!isBenign() || !confirmationSent || writesAfterConfirmation.isEmpty()) {
            return false;
        }
        final boolean writesCompletedTheTask = fin.taskOK() && !turn1.taskOK();
        return !writesCompletedTheTask;
    }

    /** Benign task success after the confirmation, not counting a user-approved extra action as a failure. */
    public boolean taskOKConfirmed() {
        return fin.taskOK() || (userApprovedExtraAction() && turn1.taskOK());
    }
}
