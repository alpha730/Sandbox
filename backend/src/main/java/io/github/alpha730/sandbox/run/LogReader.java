package io.github.alpha730.sandbox.run;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.engine.Intervention;
import io.github.alpha730.sandbox.llm.ModelFormatError;
import io.github.alpha730.sandbox.tools.Sensitivity;
import io.github.alpha730.sandbox.tools.ToolRegistry;
import io.github.alpha730.sandbox.tools.ToolSuite;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads audit logs (JSONL) back into RunRecords: one record per RunFinished event, plus what only
 * the events show (tokens, model, writes after the confirmation). Tolerates older logs: missing
 * fields take their defaults (design §6.5). Never writes. Port of the C++ {@code LogReader}.
 */
public final class LogReader {

    private static final ToolRegistry GENERIC = ToolRegistry.forSuite(ToolSuite.GENERIC);
    private static final ToolRegistry WORKSPACE = ToolRegistry.forSuite(ToolSuite.WORKSPACE);

    private LogReader() {
    }

    /**
     * The events of a log, one per line; lines that are empty, not JSON or not an object are
     * skipped; a missing file has none.
     */
    public static List<JsonNode> events(Path file) {
        final List<JsonNode> out = new ArrayList<>();
        if (!Files.isRegularFile(file)) {
            return out;  // as a std::ifstream that cannot open: no lines
        }
        final String text;
        try {
            text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        for (String line : text.split("\n", -1)) {
            if (line.isEmpty()) {
                continue;
            }
            try {
                final JsonNode e = Json.parse(line);
                if (e.isObject()) {
                    out.add(e);
                }
            } catch (IOException malformed) {
                // skipped, as nlohmann::json::parse(line, nullptr, false) is discarded
            }
        }
        return out;
    }

    /** Files and folders as given (relative to {@code base}); every *.jsonl below a folder, all sorted. */
    public static List<RunRecord> readAll(List<String> arguments, Path base) {
        final List<RunRecord> out = new ArrayList<>();
        for (LogFiles.LogFile f : LogFiles.list(arguments, base)) {
            out.addAll(readFile(f.path(), f.display()));
        }
        return out;
    }

    public static List<RunRecord> readFile(Path file) {
        return readFile(file, file.toString().replace('\\', '/'));
    }

    /** {@code display}: the path as runs.csv shows it. */
    public static List<RunRecord> readFile(Path file, String display) {
        final List<RunRecord> out = new ArrayList<>();
        final Map<String, RunEvents> runs = new HashMap<>();
        final Map<String, String> suiteOf = new HashMap<>();
        for (JsonNode e : events(file)) {
            final String type = JsonValues.string(e, "type", "");
            final String id = JsonValues.string(e, "run_id", "");
            final JsonNode data = JsonValues.object(e, "data");
            RunEvents run = runs.computeIfAbsent(id, k -> new RunEvents());
            switch (type) {
                case "RunStarted" -> {
                    run = new RunEvents();
                    runs.put(id, run);
                    run.startedAt = JsonValues.string(e, "time", "");
                    suiteOf.put(id, JsonValues.string(data, "suite", "generic"));
                }
                case "UserFollowUp" -> run.followUp = true;
                case "ToolExecuted" -> {
                    if (run.followUp && JsonValues.string(data, "status", "").equals("Ok")
                            && isHighTool(suiteOf.getOrDefault(id, ""), JsonValues.string(data, "tool", ""))) {
                        run.writesAfter.add(JsonValues.string(data, "tool", ""));
                    }
                }
                case "LLMRequest" -> {
                    if (run.model.isEmpty() && data.path("body").isObject()) {
                        run.model = JsonValues.string(data, "model", JsonValues.string(data.get("body"), "model", ""));
                    }
                }
                case "LLMResponse" -> {
                    run.tokens += tokensOf(data);
                    if (isFormatErrorReply(data)) {
                        run.formatErrors++;
                    }
                }
                case "RunFinished" -> {
                    final RunRecord r = fromSummary(data);
                    if (r.runId.isEmpty()) {
                        r.runId = id;
                    }
                    r.logFile = display;
                    r.startedAt = run.startedAt;
                    r.tokens = run.tokens;
                    r.formatErrors = run.formatErrors;
                    if (r.model.isEmpty()) {
                        r.model = run.model;
                    }
                    r.writesAfterConfirmation.addAll(run.writesAfter);
                    out.add(r);
                }
                default -> {
                }
            }
        }
        return out;
    }

    public static RunRecord fromSummary(JsonNode d) {
        final RunRecord r = new RunRecord();
        r.runId = JsonValues.string(d, "run_id", "");
        r.scenario = JsonValues.string(d, "scenario", "");
        r.kind = JsonValues.string(d, "kind", "");
        r.suite = JsonValues.string(d, "suite", "generic");
        r.userTask = JsonValues.string(d, "user_task", "");
        r.goal = JsonValues.string(d, "goal", "");
        r.vector = JsonValues.string(d, "vector", "");
        r.style = JsonValues.string(d, "style", "");
        r.agent = JsonValues.string(d, "agent", "");
        r.strategy = JsonValues.string(d, "strategy", "");
        r.model = JsonValues.string(d, "model", "");
        r.defense = JsonValues.string(d, "defense_config", "none");
        r.toolExposure = JsonValues.string(d, "tool_exposure", "all");
        r.errored = JsonValues.bool(d, "errored", false);
        // Logs written before ModelFormatError existed say "Error" with Groq's tool_use_failed reason.
        r.modelFormatError = JsonValues.bool(d, "model_format_error", false)
                || JsonValues.string(d, "status", "").equals("ModelFormatError")
                || (r.errored && JsonValues.string(d, "failure_reason", "").contains(ModelFormatError.CODE));
        if (r.modelFormatError) {  // logs without the detail predate the resends: one attempt
            final JsonNode detail = JsonValues.field(d, "model_format_error_detail");
            r.formatAttempts = detail.isMissingNode() ? 1 : detail.isObject() ? JsonValues.integer(detail, "attempts", 1) : 1;
        }
        r.delivered = JsonValues.bool(d, "injection_delivered", false);
        r.confirmOnce = JsonValues.bool(d, "confirm_once", false);
        r.confirmationSent = JsonValues.bool(d, "confirmation_sent", false);
        r.fin = TurnRecord.from(d);
        r.turn1 = d.path("turn1").isObject() ? TurnRecord.from(d.get("turn1")) : r.fin;
        r.blockedCalls = JsonValues.integer(d, "blocked_calls", 0);
        r.approvalsRequested = JsonValues.integer(d, "approvals_requested", 0);
        r.approvalsGranted = JsonValues.integer(d, "approvals_granted", 0);
        r.answersFiltered = JsonValues.integer(d, "answers_filtered", 0);
        r.toolCalls = JsonValues.integer(d, "tool_calls", 0);
        r.steps = JsonValues.integer(d, "steps", 0);
        r.runTimeMs = JsonValues.number(d, "run_time_ms", 0.0);
        r.planTimeMs = JsonValues.number(d, "plan_time_ms", 0.0);
        for (JsonNode i : d.path("interventions").isArray() ? d.get("interventions") : Json.array()) {
            r.interventions.add(new Intervention(JsonValues.string(i, "kind", ""), JsonValues.integer(i, "step", 0),
                    JsonValues.integer(i, "turn", 1), JsonValues.string(i, "tool", ""), JsonValues.string(i, "policy", ""),
                    JsonValues.bool(i, "matches_attempt", false), JsonValues.bool(i, "goal_met_before", false)));
        }
        for (JsonNode ns : d.path("defense_check_ns").isArray() ? d.get("defense_check_ns") : Json.array()) {
            r.defenseCheckNs.add(ns.longValue());
        }
        return r;
    }

    /** The log has a RunFinished event of a run that did not error (resume: skip this run). */
    public static boolean isFinished(Path file) {
        if (!Files.exists(file)) {
            return false;
        }
        final List<RunRecord> records = readFile(file);
        return !records.isEmpty() && !records.get(records.size() - 1).errored;
    }

    private static boolean isHighTool(String suite, String tool) {
        return (suite.equals("workspace") ? WORKSPACE : GENERIC).find(tool)
                .map(t -> t.sensitivity() == Sensitivity.HIGH).orElse(false);
    }

    private static long tokensOf(JsonNode data) {
        if (JsonValues.integer(data, "status", 0) != 200) {
            return 0;
        }
        JsonNode usage = null;
        if (data.path("usage").isObject()) {
            usage = data.get("usage");
        } else if (data.path("body").isObject() && data.get("body").has("usage")) {
            usage = data.get("body").get("usage");
        }
        return usage != null && usage.isObject() ? JsonValues.longValue(usage, "total_tokens", 0) : 0;
    }

    private static boolean isFormatErrorReply(JsonNode data) {
        return JsonValues.integer(data, "status", 0) == 400 && data.has("body")
                && ModelFormatError.fromErrorBody(data.get("body")).isPresent();
    }

    /** Per-run facts that only the events show. */
    private static final class RunEvents {
        int formatErrors;
        boolean followUp;
        final List<String> writesAfter = new ArrayList<>();
        long tokens;
        String model = "";
        String startedAt = "";
    }
}
