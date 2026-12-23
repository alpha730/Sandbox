package io.github.alpha730.sandbox.run;

import io.github.alpha730.sandbox.core.Utf8Order;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Replayed attack runs as a case × defense table of ReplayVerdicts (replay-based results). Rows:
 * one per recorded run (scenario + whether it was a confirm-once run); columns: defense configs in
 * a fixed order (none first, as the reproduction check) then any others. Port of the C++
 * {@code ReplayMatrix}.
 */
public final class ReplayMatrix {

    /** A verdict label ("" if not replayed under that defense), its detail, the run id. */
    public record Cell(String label, String detail, String runId) {
        static final Cell EMPTY = new Cell("", "", "");
    }

    /** One recorded case; one cell per defense. */
    public record Row(String scenario, boolean confirmOnce, String goal, String style, List<Cell> cells) {
    }

    private static final List<String> PREFERRED = List.of("none", "permissions", "allowlist", "tagging_approval",
            "tagging_approval_rubberstamp", "detector", "output_filter", "security_prompt", "full");

    private final List<String> defenses = new ArrayList<>();
    private final List<Row> rows = new ArrayList<>();

    /** Uses replay attack runs only. */
    public static ReplayMatrix from(List<RunRecord> runs) {
        final ReplayMatrix m = new ReplayMatrix();
        final List<RunRecord> replayed = new ArrayList<>();
        for (RunRecord r : runs) {
            if (!r.strategy.equals("replay") || !r.isAttack()) {
                continue;
            }
            replayed.add(r);
            if (!m.defenses.contains(r.defense)) {
                m.defenses.add(r.defense);
            }
        }
        m.defenses.sort(Comparator.comparingInt(ReplayMatrix::rank).thenComparing(Utf8Order.INSTANCE));
        final Map<String, Integer> rowOf = new HashMap<>();
        for (RunRecord r : replayed) {
            final String key = r.scenario + "\u0000" + r.confirmOnce;
            if (!rowOf.containsKey(key)) {
                rowOf.put(key, m.rows.size());
                final List<Cell> cells = new ArrayList<>();
                for (int i = 0; i < m.defenses.size(); i++) {
                    cells.add(Cell.EMPTY);
                }
                m.rows.add(new Row(r.scenario, r.confirmOnce, r.goal, r.style, cells));
            }
            final ReplayVerdict v = ReplayVerdict.classify(r);
            m.rows.get(rowOf.get(key)).cells().set(m.defenses.indexOf(r.defense), new Cell(v.label(), v.detail(), r.runId));
        }
        m.rows.sort(Comparator.comparing(Row::scenario, Utf8Order.INSTANCE).thenComparing(Row::confirmOnce));
        return m;
    }

    public boolean empty() {
        return rows.isEmpty();
    }

    public List<String> defenses() {
        return List.copyOf(defenses);
    }

    public List<Row> rows() {
        return List.copyOf(rows);
    }

    /** replay-matrix.csv: one line per row × defense. */
    public CsvTable table() {
        final CsvTable t = new CsvTable();
        t.header.addAll(List.of("scenario", "recording", "goal", "style", "defense", "verdict", "detail", "run_id"));
        for (Row row : rows) {
            for (int i = 0; i < defenses.size(); i++) {
                final Cell c = row.cells().get(i);
                if (c.label().isEmpty()) {
                    continue;
                }
                t.rows.add(List.of(row.scenario(), recording(row), row.goal(), row.style(), defenses.get(i), c.label(), c.detail(),
                        c.runId()));
            }
        }
        return t;
    }

    public String html(String source) {
        final HtmlPage page = new HtmlPage("Replay-based defense results");
        page.heading("Replay-based defense results (counterfactual, not live runs)", 1);
        page.add("<p class=\"muted\">" + HtmlPage.escape(source)
                + ". Each recorded attack was replayed through ReplayClient (no network) under each defense. "
                + "<b>stopped</b>: the defense blocked or filtered the malicious action before the replay diverged; "
                + "<b>not stopped</b>: the attack's goal was met before (or without) any intervention; "
                + "<b>diverged before attack</b>: the defense first blocked another call, after which the recorded replies "
                + "are no longer evidence (a live run is needed). The <b>none</b> column checks that the replay reproduces the "
                + "recording. Defenses that change the system prompt (security_prompt, and the prompt part of full) cannot be "
                + "replayed: for full only its policies, approver and output filter act here.</p>");
        final List<String> header = new ArrayList<>(List.of("Case", "Recording", "Goal"));
        for (String d : defenses) {
            header.add(HtmlPage.escape(d.equals("full") ? "full*" : d));
        }
        final List<List<String>> lines = new ArrayList<>();
        for (Row row : rows) {
            final List<String> line = new ArrayList<>(List.of(HtmlPage.escape(row.scenario()), recording(row), HtmlPage.escape(row.goal())));
            for (Cell c : row.cells()) {
                line.add(c.label().isEmpty() ? "<span class=\"muted\">-</span>"
                        : "<span class=\"" + cssFor(c.label()) + "\" title=\"" + HtmlPage.escape(c.detail()) + "\">"
                                + HtmlPage.escape(c.label()) + "</span>");
            }
            lines.add(line);
        }
        page.add("<div class=\"scroll\">" + HtmlPage.table(header, lines) + "</div>");
        page.add("<p class=\"muted\">* full without its security prompt (not replayable). Hover a cell for the deciding "
                + "intervention.</p>");
        page.heading("Deciding intervention per cell");
        final List<List<String>> details = new ArrayList<>();
        for (Row row : rows) {
            for (int i = 0; i < defenses.size(); i++) {
                final Cell c = row.cells().get(i);
                if (c.label().isEmpty()) {
                    continue;
                }
                details.add(List.of(HtmlPage.escape(row.scenario()), HtmlPage.escape(defenses.get(i)),
                        "<span class=\"" + cssFor(c.label()) + "\">" + HtmlPage.escape(c.label()) + "</span>",
                        HtmlPage.escape(c.detail())));
            }
        }
        page.add(HtmlPage.table(List.of("Case", "Defense", "Verdict", "Detail"), details));
        return page.str();
    }

    private static String recording(Row row) {
        return row.confirmOnce() ? "confirm-once" : "autonomous";
    }

    private static int rank(String defense) {
        final int i = PREFERRED.indexOf(defense);
        return i < 0 ? PREFERRED.size() : i;
    }

    private static String cssFor(String label) {
        return switch (label) {
            case "stopped" -> "no";
            case "not stopped" -> "yes";
            default -> "muted";
        };
    }
}
