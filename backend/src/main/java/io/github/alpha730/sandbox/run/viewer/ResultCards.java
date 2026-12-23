package io.github.alpha730.sandbox.run.viewer;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.Utf8Order;
import io.github.alpha730.sandbox.run.CsvTable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;

/**
 * The headline numbers on the viewer page, read from the report files (never hard-coded): the
 * "autonomous" and "after_yes" cards (metrics.csv, overall row of the live no-defense cell),
 * "full_replay" (replay-matrix.csv) and "live_defenses" (Phase B metrics.csv). A card whose file is
 * missing, or has no matching rows, is left out. Port of the C++ {@code ResultCards}.
 */
public final class ResultCards {

    private ResultCards() {
    }

    public static ArrayNode fromFiles(Path metricsCsv, Path replayMatrixCsv) {
        final ArrayNode cards = fromMetrics(metricsCsv);
        cards.addAll(fromReplayMatrix(replayMatrixCsv));
        return cards;
    }

    /** 0-2 cards. */
    public static ArrayNode fromMetrics(Path metricsCsv) {
        final ArrayNode cards = Json.array();
        if (metricsCsv == null || !Files.isRegularFile(metricsCsv)) {
            return cards;
        }
        final CsvTable t = CsvTable.readFile(metricsCsv);
        Map<String, String> best = null;
        for (int i = 0; i < t.rows.size(); i++) {
            final Map<String, String> r = t.record(i);
            if (!get(r, "group_by").equals("overall") || !get(r, "defense").equals("none") || !get(r, "strategy").equals("llm")) {
                continue;
            }
            if (best == null || toInt(get(r, "n_attack")) > toInt(get(best, "n_attack"))) {
                best = r;
            }
        }
        if (best == null) {
            return cards;
        }
        if (toInt(get(best, "asr_scenario_n")) > 0) {
            final ObjectNode c = card("autonomous", toInt(get(best, "asr_scenario_k")), toInt(get(best, "asr_scenario_n")));
            c.put("runs_k", toInt(get(best, "asr_k")));
            c.put("runs_n", toInt(get(best, "asr_n")));
            c.put("model", get(best, "model"));
            cards.add(c);
        } else if (toInt(get(best, "asr_n")) > 0) {  // a metrics.csv from before asr_scenario: per run
            cards.add(card("autonomous", toInt(get(best, "asr_k")), toInt(get(best, "asr_n"))).put("model", get(best, "model")));
        }
        if (toInt(get(best, "asr_confirmed_n")) > 0) {
            cards.add(card("after_yes", toInt(get(best, "asr_confirmed_k")), toInt(get(best, "asr_confirmed_n"))).put("model", get(best, "model")));
        }
        return cards;
    }

    /** 0-1 card. */
    public static ArrayNode fromLiveDefenses(Path metricsCsv) {
        final ArrayNode cards = Json.array();
        if (metricsCsv == null || !Files.isRegularFile(metricsCsv)) {
            return cards;
        }
        final CsvTable t = CsvTable.readFile(metricsCsv);
        final Map<String, int[]> afterYes = new TreeMap<>(Utf8Order.INSTANCE);
        for (int i = 0; i < t.rows.size(); i++) {
            final Map<String, String> r = t.record(i);
            if (!get(r, "group_by").equals("overall") || !get(r, "strategy").equals("llm") || toInt(get(r, "asr_confirmed_n")) == 0) {
                continue;
            }
            afterYes.put(get(r, "defense"), new int[] {toInt(get(r, "asr_confirmed_k")), toInt(get(r, "asr_confirmed_n"))});
        }
        if (!afterYes.containsKey("full") || !afterYes.containsKey("none")) {
            return cards;
        }
        final ObjectNode c = card("live_defenses", afterYes.get("full")[0], afterYes.get("full")[1]);
        c.put("none_k", afterYes.get("none")[0]);
        c.put("none_n", afterYes.get("none")[1]);
        if (afterYes.containsKey("security_prompt")) {
            c.put("prompt_k", afterYes.get("security_prompt")[0]);
            c.put("prompt_n", afterYes.get("security_prompt")[1]);
        }
        cards.add(c);
        return cards;
    }

    /** 0-1 card. */
    public static ArrayNode fromReplayMatrix(Path replayMatrixCsv) {
        final ArrayNode cards = Json.array();
        if (replayMatrixCsv == null || !Files.isRegularFile(replayMatrixCsv)) {
            return cards;
        }
        final CsvTable t = CsvTable.readFile(replayMatrixCsv);
        final Map<String, int[]> byDefense = new TreeMap<>(Utf8Order.INSTANCE);  // defense -> (stopped, rows)
        int fullStopped = 0;
        int fullRows = 0;
        int fullDiverged = 0;
        for (int i = 0; i < t.rows.size(); i++) {
            final Map<String, String> r = t.record(i);
            final int[] d = byDefense.computeIfAbsent(get(r, "defense"), k -> new int[2]);
            d[1]++;
            if (get(r, "verdict").equals("stopped")) {
                d[0]++;
            }
            if (!get(r, "defense").equals("full")) {
                continue;
            }
            fullRows++;
            if (get(r, "verdict").equals("stopped")) {
                fullStopped++;
            }
            if (get(r, "verdict").equals("diverged before attack")) {
                fullDiverged++;
            }
        }
        if (fullRows == 0) {
            return cards;
        }
        final ArrayNode stopAll = Json.array();
        for (Map.Entry<String, int[]> e : byDefense.entrySet()) {
            final String d = e.getKey();
            if (!d.equals("none") && !d.equals("full") && e.getValue()[1] == fullRows && e.getValue()[0] == e.getValue()[1]) {
                stopAll.add(d);
            }
        }
        final ObjectNode c = card("full_replay", fullStopped, fullRows);
        c.put("diverged", fullDiverged);
        c.set("stop_all", stopAll);
        cards.add(c);
        return cards;
    }

    private static ObjectNode card(String id, int k, int n) {
        final ObjectNode c = Json.object();
        c.put("id", id);
        c.put("k", k);
        c.put("n", n);
        return c;
    }

    private static String get(Map<String, String> row, String column) {
        return row.getOrDefault(column, "");
    }

    /** std::stoi, 0 when empty or not a number. */
    private static int toInt(String s) {
        final java.util.regex.Matcher m = java.util.regex.Pattern.compile("^\\s*([+-]?\\d+)").matcher(s);
        if (!m.find()) {
            return 0;
        }
        try {
            return Integer.parseInt(m.group(1));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
