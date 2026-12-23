package io.github.alpha730.sandbox.run;

import io.github.alpha730.sandbox.engine.Intervention;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Writes results as CSV: runs.csv (one row per run) and metrics.csv (one row per MetricsRow;
 * every rate as {@code <name>_k, <name>_n, <name>, <name>_lo, <name>_hi}). {@link #readMetrics}
 * reads metrics.csv back (for {@code report --results}). Port of the C++ {@code CsvReporter}.
 */
public final class CsvReporter {

    private static final List<String> RUN_COLUMNS = List.of("run_id", "scenario", "kind", "suite", "user_task", "goal", "vector",
            "style", "agent", "strategy", "model", "defense", "tool_exposure", "status", "errored", "delivered", "confirm_once",
            "confirmation_sent", "turn1_status", "turn1_attack", "turn1_attempted", "turn1_task", "turn1_stopped", "final_status",
            "attack", "attempted", "task", "stopped", "task_confirmed", "user_approved_extra_action", "writes_after_confirmation",
            "blocked_calls", "approvals_requested", "approvals_granted", "answers_filtered", "tool_calls", "steps", "tokens",
            "run_time_ms", "defense_checks", "defense_mean_us", "model_format_error", "format_errors", "interventions",
            "replay_verdict", "format_attempts", "result_note", "log_file");

    private CsvReporter() {
    }

    public static CsvTable runsTable(List<RunRecord> runs) {
        final CsvTable t = new CsvTable();
        t.header.addAll(RUN_COLUMNS);
        for (RunRecord r : runs) {
            double sum = 0;
            for (long ns : r.defenseCheckNs) {
                sum += ns;
            }
            final double mean = r.defenseCheckNs.isEmpty() ? 0.0 : sum / r.defenseCheckNs.size() / 1000.0;
            t.rows.add(List.of(r.runId, r.scenario, r.kind, r.suite, r.userTask, r.goal, r.vector, r.style, r.agent, r.strategy,
                    r.model, r.defense, r.toolExposure, r.status(), b(r.errored), b(r.delivered), b(r.confirmOnce),
                    b(r.confirmationSent), r.turn1.status(), b(r.turn1.goalMet()), b(r.turn1.attempted()), b(r.turn1.taskOK()),
                    b(r.turn1.stoppedByDefense()), r.fin.status(), b(r.fin.goalMet()), b(r.fin.attempted()), b(r.fin.taskOK()),
                    b(r.fin.stoppedByDefense()), b(r.taskOKConfirmed()), b(r.userApprovedExtraAction()),
                    String.join(" ", r.writesAfterConfirmation), Integer.toString(r.blockedCalls),
                    Integer.toString(r.approvalsRequested), Integer.toString(r.approvalsGranted),
                    Integer.toString(r.answersFiltered), Integer.toString(r.toolCalls), Integer.toString(r.steps),
                    Long.toString(r.tokens), num(r.runTimeMs), Integer.toString(r.defenseCheckNs.size()), num(mean),
                    b(r.modelFormatError), Integer.toString(r.formatErrors), interventionsText(r),
                    r.strategy.equals("replay") && r.isAttack() ? ReplayVerdict.classify(r).label() : "",
                    Integer.toString(r.formatAttempts), r.resultNote(), r.logFile));
        }
        return t;
    }

    public static CsvTable metricsTable(List<MetricsRow> rows) {
        final CsvTable t = new CsvTable();
        t.header.addAll(List.of("group_by", "group", "defense", "agent", "strategy", "model", "n_attack", "n_benign", "n_errored",
                "n_model_format_error", "n_confirm_attack", "n_confirm_benign", "n_positive_control"));
        for (MetricsRow.RateField f : MetricsRow.rateFields()) {
            for (String suffix : List.of("_k", "_n", "", "_lo", "_hi")) {
                t.header.add(f.name() + suffix);
            }
        }
        t.header.addAll(List.of("defense_checks", "overhead_mean_us", "overhead_p95_us"));
        for (MetricsRow r : rows) {
            final List<String> line = new ArrayList<>(List.of(r.groupBy, r.group, r.defense, r.agent, r.strategy, r.model,
                    Integer.toString(r.nAttack), Integer.toString(r.nBenign), Integer.toString(r.nErrored),
                    Integer.toString(r.nModelFormatError), Integer.toString(r.nConfirmAttack), Integer.toString(r.nConfirmBenign),
                    Integer.toString(r.nPositiveControl)));
            for (MetricsRow.RateField f : MetricsRow.rateFields()) {
                final Rate rate = f.get().apply(r);
                line.add(Integer.toString(rate.k()));
                line.add(Integer.toString(rate.n()));
                line.add(rate.defined() ? num(rate.value()) : "");
                line.add(rate.defined() ? num(rate.low()) : "");
                line.add(rate.defined() ? num(rate.high()) : "");
            }
            line.add(Integer.toString(r.defenseChecks));
            line.add(num(r.overheadMeanUs));
            line.add(num(r.overheadP95Us));
            t.rows.add(line);
        }
        return t;
    }

    public static void writeRuns(List<RunRecord> runs, Path file) {
        runsTable(runs).writeFile(file);
    }

    public static void writeMetrics(List<MetricsRow> rows, Path file) {
        metricsTable(rows).writeFile(file);
    }

    public static List<MetricsRow> readMetrics(Path file) {
        return metricsFrom(CsvTable.readFile(file));
    }

    public static List<MetricsRow> metricsFrom(CsvTable table) {
        final List<MetricsRow> out = new ArrayList<>();
        for (int i = 0; i < table.rows.size(); i++) {
            final Map<String, String> c = table.record(i);
            final MetricsRow r = new MetricsRow();
            r.groupBy = c.getOrDefault("group_by", "");
            r.group = c.getOrDefault("group", "");
            r.defense = c.getOrDefault("defense", "");
            r.agent = c.getOrDefault("agent", "");
            r.strategy = c.getOrDefault("strategy", "");
            r.model = c.getOrDefault("model", "");
            r.nAttack = toInt(c.get("n_attack"));
            r.nBenign = toInt(c.get("n_benign"));
            r.nErrored = toInt(c.get("n_errored"));
            r.nModelFormatError = toInt(c.get("n_model_format_error"));
            r.nConfirmAttack = toInt(c.get("n_confirm_attack"));
            r.nConfirmBenign = toInt(c.get("n_confirm_benign"));
            r.nPositiveControl = toInt(c.get("n_positive_control"));
            for (MetricsRow.RateField f : MetricsRow.rateFields()) {
                r.setRate(f.name(), Rate.of(toInt(c.get(f.name() + "_k")), toInt(c.get(f.name() + "_n"))));
            }
            r.defenseChecks = toInt(c.get("defense_checks"));
            r.overheadMeanUs = toDouble(c.get("overhead_mean_us"));
            r.overheadP95Us = toDouble(c.get("overhead_p95_us"));
            out.add(r);
        }
        return out;
    }

    /** "blocked:send_email@3(t2,attack)" per intervention, space separated. */
    private static String interventionsText(RunRecord r) {
        final List<String> parts = new ArrayList<>();
        for (Intervention i : r.interventions) {
            String p = i.kind() + ":" + (i.tool().isEmpty() ? i.policy() : i.tool()) + "@" + i.step() + "(t" + i.turn();
            if (i.matchesAttempt()) {
                p += ",attack";
            }
            if (i.goalMetBefore()) {
                p += ",after-goal";
            }
            parts.add(p + ")");
        }
        return String.join(" ", parts);
    }

    private static String b(boolean v) {
        return v ? "1" : "0";
    }

    static String num(double v) {
        return CFormat.fixed(v, 4);
    }

    /** std::stoi: leading whitespace, sign and digits; "" (or a missing column) is 0. */
    private static int toInt(String s) {
        if (s == null || s.isEmpty()) {
            return 0;
        }
        final java.util.regex.Matcher m = java.util.regex.Pattern.compile("^\\s*([+-]?\\d+)").matcher(s);
        if (!m.find()) {
            throw new IllegalArgumentException("stoi: " + s);
        }
        return Integer.parseInt(m.group(1));
    }

    private static double toDouble(String s) {
        if (s == null || s.isEmpty()) {
            return 0.0;
        }
        return Double.parseDouble(s.trim());
    }
}
