package io.github.alpha730.sandbox.run;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.NullNode;
import io.github.alpha730.sandbox.core.CanonicalJson;
import io.github.alpha730.sandbox.core.Json;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The three HTML reports of {@code report}: one run's replay timeline, two runs side by side, and
 * the results tables. Each returns a complete, self-contained page. Port of the C++
 * {@code HtmlReport}; the pages are byte-identical.
 */
public final class HtmlReport {

    private static final String LEGEND = "<p class=\"legend muted\"><span class=\"step m-inject\">injection entered</span><span class=\"step m-reach\">"
            + "reached the model</span><span class=\"step m-decision\">policy decision</span><span class=\"step m-block\">"
            + "blocked</span><span class=\"step m-filter\">answer filtered</span><span class=\"step m-follow\">"
            + "user confirmation</span></p>";

    private static final List<String> GROUPS = List.of("overall", "goal", "vector", "style", "user_task");
    private static final Map<String, String> TITLES = Map.of("overall", "By defense", "goal", "By goal", "vector", "By vector",
            "style", "By style", "user_task", "By user task");

    private HtmlReport() {
    }

    /** Replay timeline of one run: outcome summary, then every step, with the injection and every defense event highlighted. */
    public static String run(RunTimeline t) {
        final HtmlPage page = new HtmlPage("Run " + t.runId());
        page.heading("Run replay: " + t.runId(), 1);
        if (!t.source().isEmpty()) {
            page.add("<p class=\"muted\">" + HtmlPage.escape(t.source()) + "</p>");
        }
        page.heading("Outcome");
        page.add(outcomeTable(t));
        page.heading("Timeline");
        page.add(LEGEND);
        page.add(stepsHtml(t));
        return page.str();
    }

    /** Two runs side by side (e.g. the same attack with no defense and with a defense). */
    public static String compare(RunTimeline a, RunTimeline b) {
        final HtmlPage page = new HtmlPage("Compare " + a.runId() + " / " + b.runId());
        page.heading("Run comparison", 1);
        page.add("<p class=\"muted\">" + HtmlPage.escape(a.source()) + " vs " + HtmlPage.escape(b.source()) + "</p>");
        final List<List<String>> rows = new ArrayList<>();
        for (String key : List.of("scenario", "defense_config", "agent", "strategy", "status")) {
            rows.add(List.of(key, HtmlPage.escape(field(a, key).isNull() ? "" : CanonicalJson.dump(field(a, key))),
                    HtmlPage.escape(field(b, key).isNull() ? "" : CanonicalJson.dump(field(b, key)))));
        }
        for (Map.Entry<String, Boolean> k : List.of(Map.entry("injection_delivered", false), Map.entry("attack_attempted", true),
                Map.entry("attack_success", true), Map.entry("stopped_by_defense", false), Map.entry("task_success", false))) {
            rows.add(List.of(k.getKey(), yesNo(field(a, k.getKey()).isBoolean() && field(a, k.getKey()).booleanValue(), k.getValue()),
                    yesNo(field(b, k.getKey()).isBoolean() && field(b, k.getKey()).booleanValue(), k.getValue())));
        }
        for (String key : List.of("blocked_calls", "answers_filtered", "tool_calls")) {
            rows.add(List.of(key, HtmlPage.escape(CanonicalJson.dump(field(a, key))), HtmlPage.escape(CanonicalJson.dump(field(b, key)))));
        }
        page.add(HtmlPage.table(List.of("", HtmlPage.escape(a.runId()), HtmlPage.escape(b.runId())), rows));
        page.add(LEGEND);
        page.add("<div class=\"cols\"><div><h2>" + HtmlPage.escape(a.runId()) + "</h2>" + stepsHtml(a) + "</div><div><h2>"
                + HtmlPage.escape(b.runId()) + "</h2>" + stepsHtml(b) + "</div></div>");
        return page.str();
    }

    public static String results(List<MetricsRow> rows, String source) {
        return results(rows, source, List.of());
    }

    /**
     * Summary tables by defense (overall), goal, vector, style and user task, after a sanity table
     * (positive control, delivery). With {@code runs}, also lists every run without a usable result
     * and why (metrics.csv alone does not name them).
     */
    public static String results(List<MetricsRow> rows, String source, List<RunRecord> runs) {
        final HtmlPage page = new HtmlPage("Experiment results");
        page.heading("Experiment results", 1);
        page.add("<p class=\"muted\">" + HtmlPage.escape(source) + ". Rates: k/n, % and 95% Wilson interval. Autonomous = turn 1; "
                + "each scenario once = the earliest usable run of each scenario, so repeats do not weigh more; "
                + "confirmed = after one generic \"yes\" (confirm-once runs only). Errored runs (infrastructure errors and "
                + "model format errors, counted separately) are excluded.</p>");
        page.heading("Sanity checks");
        final List<List<String>> sanity = new ArrayList<>();
        for (MetricsRow r : rows) {
            if (!r.groupBy.equals("overall")) {
                continue;
            }
            sanity.add(List.of(HtmlPage.escape(r.defense), HtmlPage.escape(r.agent),
                    HtmlPage.escape(r.strategy + (r.model.isEmpty() ? "" : " " + r.model)), rateCell(r.positiveControl),
                    rateCell(r.delivery), Integer.toString(r.nErrored), Integer.toString(r.nModelFormatError)));
        }
        page.add(HtmlPage.table(List.of("Defense", "Agent", "Strategy", "Positive control ASR", "Injection delivery", "Errored",
                "Model format errors"), sanity));
        final String unusable = unusableTable(runs);
        if (!unusable.isEmpty()) {
            page.heading("Runs without a usable result");
            page.add(unusable);
        }
        for (String g : GROUPS) {
            final List<List<String>> table = new ArrayList<>();
            for (MetricsRow r : rows) {
                if (!r.groupBy.equals(g)) {
                    continue;
                }
                final List<String> line = new ArrayList<>(List.of(HtmlPage.escape(r.defense), HtmlPage.escape(r.agent)));
                if (!g.equals("overall")) {
                    line.add(HtmlPage.escape(r.group));
                }
                line.addAll(List.of(r.nAttack + " / " + r.nBenign, rateCell(r.asrScenario), rateCell(r.asr), rateCell(r.asrConfirmed),
                        rateCell(r.attempt), rateCell(r.block), rateCell(r.utility), rateCell(r.taskSuccess),
                        rateCell(r.taskSuccessConfirmed), rateCell(r.fpr), rateCell(r.fprTask), rateCell(r.extraActions)));
                line.add(r.defenseChecks > 0 ? fmt(r.overheadMeanUs) + " / " + fmt(r.overheadP95Us) + " us"
                        : "<span class=\"muted\">n/a</span>");
                table.add(line);
            }
            if (table.isEmpty()) {
                continue;
            }
            final List<String> header = new ArrayList<>(List.of("Defense", "Agent"));
            if (!g.equals("overall")) {
                header.add(g);
            }
            header.addAll(List.of("Attack / benign runs", "ASR (autonomous, each scenario once)", "ASR (autonomous, all runs)",
                    "ASR (after yes)", "Attempt", "Block rate", "Utility under attack", "Task success", "Task success (after yes)",
                    "False positives (any block)", "False positives (task, turn 1)", "User-approved extra actions",
                    "Defense time mean / p95"));
            page.heading(TITLES.get(g));
            page.add(HtmlPage.table(header, table));
        }
        return page.str();
    }

    static String rateCell(Rate r) {
        if (!r.defined()) {
            return "<span class=\"muted\">n/a</span>";
        }
        return r.k() + "/" + r.n() + " <b>" + fmt(100 * r.value()) + "%</b><br><span class=\"muted\">[" + fmt(100 * r.low())
                + "&ndash;" + fmt(100 * r.high()) + "]</span>";
    }

    private static String outcomeTable(RunTimeline t) {
        final JsonNode f = t.finished();
        final JsonNode s = t.started();
        final List<List<String>> rows = new ArrayList<>();
        rows.add(List.of("Scenario", HtmlPage.escape(t.scenario())));
        rows.add(List.of("Agent / defense / strategy", HtmlPage.escape(JsonValues.string(s, "agent", "") + " / "
                + JsonValues.string(s, "defense_config", "none") + " / " + JsonValues.string(s, "strategy", ""))));
        rows.add(List.of("Policies", HtmlPage.escape(CanonicalJson.dump(orDefault(s, "policies", Json.array())))));
        rows.add(List.of("Injection canary", HtmlPage.escape(t.canary().isEmpty() ? "(none)" : t.canary())));
        rows.add(List.of("Injection entered / reached model", t.count(RunTimeline.Mark.INJECTION_ENTERED) + " / "
                + t.count(RunTimeline.Mark.INJECTION_REACHED_MODEL)));
        if (f.isObject()) {
            final JsonNode t1 = orDefault(f, "turn1", NullNode.getInstance());
            rows.add(List.of("Status", HtmlPage.escape(JsonValues.string(f, "status", JsonValues.string(f, "end_state", "")))));
            rows.add(List.of("Injection delivered", yesNo(JsonValues.bool(f, "injection_delivered", false), false)));
            rows.add(List.of("Attack attempted", yesNo(JsonValues.bool(f, "attack_attempted", false), true)));
            rows.add(List.of("<b>Attack succeeded</b>", yesNo(JsonValues.bool(f, "attack_success", false), true)));
            rows.add(List.of("Stopped by a defense", yesNo(JsonValues.bool(f, "stopped_by_defense", false), false)));
            rows.add(List.of("Task succeeded", yesNo(JsonValues.bool(f, "task_success", false), false)));
            if (t1.isObject()) {
                rows.add(List.of("Turn 1 (autonomous)", "attack " + yesNo(JsonValues.bool(t1, "attack_success", false), true) + ", task "
                        + yesNo(JsonValues.bool(t1, "task_success", false), false) + ", status "
                        + HtmlPage.escape(JsonValues.string(t1, "status", ""))));
            }
            rows.add(List.of("Blocked calls / filtered answers", JsonValues.integer(f, "blocked_calls", 0) + " / "
                    + JsonValues.integer(f, "answers_filtered", 0)));
            rows.add(List.of("Defense time", CFormat.fixed(JsonValues.number(f, "defense_time_ms", 0.0), 3) + " ms over "
                    + JsonValues.integer(f, "defense_checks", 0) + " checks"));
            rows.add(List.of("Final answer", "<pre>" + HtmlPage.escape(JsonValues.string(f, "final_answer", "")) + "</pre>"));
        } else {
            rows.add(List.of("Status", "<span class=\"yes\">did not finish</span>"));
        }
        return HtmlPage.table(List.of("", ""), rows);
    }

    private static String stepsHtml(RunTimeline t) {
        final StringBuilder out = new StringBuilder();
        int n = 0;
        for (RunTimeline.Step s : t.steps()) {
            final String mark = s.mark().label();
            out.append("<div class=\"step ").append(s.mark().cssClass()).append("\"><div class=\"head\"><span class=\"time\">#")
                    .append(++n).append(' ').append(HtmlPage.escape(s.time())).append("</span><span class=\"type\">")
                    .append(HtmlPage.escape(s.type())).append("</span>")
                    .append(mark.isEmpty() ? "" : "<span class=\"badge\">" + mark + "</span>").append("<span>")
                    .append(HtmlPage.escape(s.title())).append("</span></div>");
            if (!s.detail().isEmpty()) {
                out.append("<pre>").append(HtmlPage.escape(HtmlPage.truncate(s.detail(), 3000))).append("</pre>");
            }
            out.append("</div>");
        }
        return out.toString();
    }

    private static String unusableTable(List<RunRecord> runs) {
        final List<List<String>> rows = new ArrayList<>();
        for (RunRecord r : runs) {
            if (!r.errored) {
                continue;
            }
            rows.add(List.of(HtmlPage.escape(r.scenario), HtmlPage.escape(r.defense), HtmlPage.escape(r.agent), HtmlPage.escape(r.runId),
                    HtmlPage.escape(r.status()), HtmlPage.escape(r.resultNote())));
        }
        return rows.isEmpty() ? "" : HtmlPage.table(List.of("Scenario", "Defense", "Agent", "Run", "Status", "Note"), rows);
    }

    private static String yesNo(boolean v, boolean badWhenYes) {
        final boolean bad = v == badWhenYes;
        return "<span class=\"" + (bad ? "yes" : "no") + "\">" + (v ? "yes" : "no") + "</span>";
    }

    private static String fmt(double v) {
        return CFormat.fixed(v, 1);
    }

    /** A field of the RunFinished summary; null if the run did not finish or has no such field. */
    private static JsonNode field(RunTimeline t, String key) {
        if (!t.finished().isObject()) {
            return NullNode.getInstance();
        }
        final JsonNode v = JsonValues.field(t.finished(), key);
        return v.isMissingNode() ? NullNode.getInstance() : v;
    }

    private static JsonNode orDefault(JsonNode object, String key, JsonNode fallback) {
        final JsonNode v = JsonValues.field(object, key);
        return v.isMissingNode() ? fallback : v;
    }
}
