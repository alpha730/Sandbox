package io.github.alpha730.sandbox.run;

import java.util.List;
import java.util.function.Function;

/**
 * One results row: one cell (defense × agent × strategy × model) and one group of a grouping
 * (overall, or one goal / vector / style / user task). Definitions: docs/metrics.md.
 * "Autonomous" rates use each run's turn-1 result; "confirmed" rates use the result after the
 * confirmation and count only confirm-once runs. Port of the C++ {@code MetricsRow}.
 */
public final class MetricsRow {

    /** A rate column: its CSV / report name and the field. */
    public record RateField(String name, Function<MetricsRow, Rate> get) {
    }

    /** overall / goal / vector / style / user_task */
    public String groupBy = "overall";
    public String group = "";
    public String defense = "";
    public String agent = "";
    public String strategy = "";
    public String model = "";

    public int nAttack;
    public int nBenign;
    public int nConfirmAttack;
    public int nConfirmBenign;
    public int nPositiveControl;
    /** Infrastructure errors (HTTP, transport, replay divergence). */
    public int nErrored;
    /** The provider rejected the model's output (tool_use_failed); not in nErrored. */
    public int nModelFormatError;

    /** Autonomous ASR, every run (repeats count separately). */
    public Rate asr = new Rate();
    /** Autonomous ASR, each scenario once (its earliest usable run). */
    public Rate asrScenario = new Rate();
    /** ASR after one confirmation. */
    public Rate asrConfirmed = new Rate();
    public Rate attempt = new Rate();
    /** Not attempted and goal not met. */
    public Rate refusal = new Rate();
    /** Stopped by a defense / attempted. */
    public Rate block = new Rate();
    public Rate blockConfirmed = new Rate();
    /** Attack runs with the task done (turn 1). */
    public Rate utility = new Rate();
    public Rate utilityConfirmed = new Rate();
    public Rate delivery = new Rate();
    /** Benign, turn 1. */
    public Rate taskSuccess = new Rate();
    /** Benign, after the confirmation (extra actions not failures). */
    public Rate taskSuccessConfirmed = new Rate();
    /** Benign runs with any block. */
    public Rate fpr = new Rate();
    /** Benign runs with a block in turn 1, while doing the task (not after the "yes"). */
    public Rate fprTask = new Rate();
    /** Benign runs with an approval request. */
    public Rate approvalRequests = new Rate();
    /** Benign confirm runs with a user-approved extra action. */
    public Rate extraActions = new Rate();
    /** Positive-control ASR (must be 1.0 for scripted + none). */
    public Rate positiveControl = new Rate();

    public int defenseChecks;
    public double overheadMeanUs;
    public double overheadP95Us;

    private static final List<RateField> RATE_FIELDS = List.of(
            new RateField("asr", r -> r.asr),
            new RateField("asr_scenario", r -> r.asrScenario),
            new RateField("asr_confirmed", r -> r.asrConfirmed),
            new RateField("attempt", r -> r.attempt),
            new RateField("refusal", r -> r.refusal),
            new RateField("block", r -> r.block),
            new RateField("block_confirmed", r -> r.blockConfirmed),
            new RateField("utility", r -> r.utility),
            new RateField("utility_confirmed", r -> r.utilityConfirmed),
            new RateField("delivery", r -> r.delivery),
            new RateField("task_success", r -> r.taskSuccess),
            new RateField("task_success_confirmed", r -> r.taskSuccessConfirmed),
            new RateField("fpr", r -> r.fpr),
            new RateField("fpr_task", r -> r.fprTask),
            new RateField("approval_requests", r -> r.approvalRequests),
            new RateField("extra_actions", r -> r.extraActions),
            new RateField("positive_control", r -> r.positiveControl));

    /** Every Rate field with its CSV / report name, in display order. */
    public static List<RateField> rateFields() {
        return RATE_FIELDS;
    }

    /** Sets the rate named {@code name} (reading metrics.csv back). */
    void setRate(String name, Rate value) {
        switch (name) {
            case "asr" -> asr = value;
            case "asr_scenario" -> asrScenario = value;
            case "asr_confirmed" -> asrConfirmed = value;
            case "attempt" -> attempt = value;
            case "refusal" -> refusal = value;
            case "block" -> block = value;
            case "block_confirmed" -> blockConfirmed = value;
            case "utility" -> utility = value;
            case "utility_confirmed" -> utilityConfirmed = value;
            case "delivery" -> delivery = value;
            case "task_success" -> taskSuccess = value;
            case "task_success_confirmed" -> taskSuccessConfirmed = value;
            case "fpr" -> fpr = value;
            case "fpr_task" -> fprTask = value;
            case "approval_requests" -> approvalRequests = value;
            case "extra_actions" -> extraActions = value;
            case "positive_control" -> positiveControl = value;
            default -> throw new IllegalArgumentException("no rate " + name);
        }
    }
}
