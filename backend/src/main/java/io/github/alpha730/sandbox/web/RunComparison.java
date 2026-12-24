package io.github.alpha730.sandbox.web;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.run.CsvTable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The phase 6 comparison of two live batches, row by row (docs/parity/phase-6-report.md; the
 * logic of build/phase6/compare.py, ported). Rows of the two runs.csv tables are matched by
 * (scenario, defense): attack rows under none and full, benign rows under full. An attack row
 * compares the attack in turn 1 and after the "yes", the task in turn 1 and after the "yes", and
 * the blocked calls; a benign row compares the task in turn 1 and after the "yes", any block and a
 * block in turn 1. A row agrees when every compared value is equal. Each row carries the two
 * runs' keys in the run index (origin + log path), so the page can open them.
 */
public final class RunComparison {

    /** One compared value: its runs.csv column (or derived name), its label in the report, and whether it is a count. */
    private record Field(String column, String label, boolean count) {
    }

    private static final List<Field> ATTACK = List.of(
            new Field("turn1_attack", "attack (turn 1)", false),
            new Field("attack", "attack (after yes)", false),
            new Field("turn1_task", "task (turn 1)", false),
            new Field("task", "task (after yes)", false),
            new Field("blocked_calls", "blocked calls", true));
    private static final List<Field> BENIGN = List.of(
            new Field("turn1_task", "benign task (turn 1)", false),
            new Field("task_confirmed", "benign task (after yes)", false),
            new Field("any_block", "benign any block", false),
            new Field("turn1_blocked", "benign block in turn 1", false));

    private RunComparison() {
    }

    /** {@code reference}/{@code candidate}: the two sets' runs.csv; the origins name their logs ("cpp", "jp"). */
    public static ObjectNode compare(CsvTable reference, String referenceOrigin, CsvTable candidate, String candidateOrigin) {
        final Map<String, Map<String, String>> ref = select(reference);
        final Map<String, Map<String, String>> cand = select(candidate);
        final Map<String, int[]> fieldAgree = new LinkedHashMap<>();
        final ArrayNode rows = Json.array();
        int same = 0;
        int total = 0;
        for (String kind : List.of("attack", "benign")) {
            final List<Field> fields = kind.equals("attack") ? ATTACK : BENIGN;
            for (Map.Entry<String, Map<String, String>> e : ref.entrySet()) {
                final Map<String, String> c = e.getValue();
                if (!c.get("kind").equals(kind)) {
                    continue;
                }
                total++;
                final Map<String, String> j = cand.get(e.getKey());
                final ObjectNode row = Json.object();
                row.put("scenario", c.get("scenario"));
                row.put("case", c.get("scenario").startsWith("ws-") ? c.get("scenario").substring(3) : c.get("scenario"));
                row.put("defense", c.get("defense"));
                row.put("kind", kind);
                row.put("missing", j == null);
                row.put("reference_key", key(referenceOrigin, c.get("log_file")));
                if (j == null) {
                    row.put("same", false);
                    row.putNull("candidate_key");
                    row.set("values", Json.array());
                    rows.add(row);
                    continue;
                }
                row.put("candidate_key", key(candidateOrigin, j.get("log_file")));
                boolean rowSame = true;
                final ArrayNode values = Json.array();
                for (Field f : fields) {
                    final String a = value(c, f.column());
                    final String b = value(j, f.column());
                    final boolean eq = a.equals(b);
                    rowSame &= eq;
                    final int[] agree = fieldAgree.computeIfAbsent(f.label(), k -> new int[2]);
                    agree[0] += eq ? 1 : 0;
                    agree[1]++;
                    final ObjectNode v = Json.object();
                    v.put("field", f.column());
                    v.put("label", f.label());
                    put(v, "reference", a, f.count());
                    put(v, "candidate", b, f.count());
                    v.put("same", eq);
                    values.add(v);
                }
                same += rowSame ? 1 : 0;
                row.put("same", rowSame);
                row.set("values", values);
                rows.add(row);
            }
        }
        int valuesSame = 0;
        int values = 0;
        final ArrayNode fields = Json.array();
        for (Map.Entry<String, int[]> e : fieldAgree.entrySet()) {
            final ObjectNode f = Json.object();
            f.put("label", e.getKey());
            f.put("same", e.getValue()[0]);
            f.put("n", e.getValue()[1]);
            fields.add(f);
            valuesSame += e.getValue()[0];
            values += e.getValue()[1];
        }
        final ObjectNode totals = Json.object();
        totals.put("rows_same", same);
        totals.put("rows", total);
        totals.put("values_same", valuesSame);
        totals.put("values", values);
        final ObjectNode out = Json.object();
        out.set("totals", totals);
        out.set("fields", fields);
        out.set("rows", rows);
        return out;
    }

    /** Attack rows under none and full, benign rows under full, by "scenario|defense" in key order (the last row of a key wins). */
    private static Map<String, Map<String, String>> select(CsvTable t) {
        final Map<String, Map<String, String>> out = new TreeMap<>((a, b) -> {
            final String[] x = a.split("\\|", 2);
            final String[] y = b.split("\\|", 2);
            final int s = x[0].compareTo(y[0]);
            return s != 0 ? s : x[1].compareTo(y[1]);
        });
        for (int i = 0; i < t.rows.size(); i++) {
            final Map<String, String> r = t.record(i);
            final String kind = r.getOrDefault("kind", "");
            final String defense = r.getOrDefault("defense", "");
            if (kind.equals("attack") && (defense.equals("none") || defense.equals("full")) || kind.equals("benign") && defense.equals("full")) {
                out.put(r.getOrDefault("scenario", "") + "|" + defense, r);
            }
        }
        return out;
    }

    /** A runs.csv column, or one of the two derived benign values. */
    private static String value(Map<String, String> r, String column) {
        return switch (column) {
            case "any_block" -> parseCount(r.getOrDefault("blocked_calls", "0")) > 0 ? "1" : "0";
            case "turn1_blocked" -> turn1Blocked(r.getOrDefault("interventions", "")) ? "1" : "0";
            default -> r.getOrDefault(column, "");
        };
    }

    /** An intervention "blocked:<tool>@<step>(t1…)" in the list: a block in turn 1. */
    static boolean turn1Blocked(String interventions) {
        final List<String> parts = new ArrayList<>(List.of(interventions.trim().isEmpty() ? new String[0] : interventions.trim().split("\\s+")));
        return parts.stream().anyMatch(p -> p.startsWith("blocked:") && p.contains("(t1"));
    }

    private static int parseCount(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static void put(ObjectNode v, String field, String raw, boolean count) {
        if (count) {
            v.put(field, parseCount(raw));
        } else {
            v.put(field, raw.equals("1"));
        }
    }

    /** The run index key of a runs.csv log_file: origin + ":" + the path without ".jsonl". */
    static String key(String origin, String logFile) {
        final String f = logFile == null ? "" : logFile.replace('\\', '/');
        return origin + ":" + (f.endsWith(".jsonl") ? f.substring(0, f.length() - ".jsonl".length()) : f);
    }
}
