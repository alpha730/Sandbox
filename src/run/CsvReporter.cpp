#include "sandbox/run/CsvReporter.hpp"

#include "sandbox/core/TextUtil.hpp"
#include "sandbox/run/MetricsCalculator.hpp"
#include "sandbox/run/ReplayVerdict.hpp"

#include <cstdio>

namespace sandbox {

namespace {

std::string b(bool v) { return v ? "1" : "0"; }
std::string num(double v) {
    char buf[64];
    std::snprintf(buf, sizeof buf, "%.4f", v);
    return buf;
}
int toInt(const std::string& s) { return s.empty() ? 0 : std::stoi(s); }

// "blocked:send_email@3(t2,attack)" per intervention, space separated.
std::string interventionsText(const RunRecord& r) {
    std::vector<std::string> parts;
    for (const auto& i : r.interventions) {
        std::string p = i.kind + ":" + (i.tool.empty() ? i.policy : i.tool) + "@" + std::to_string(i.step) + "(t" +
                        std::to_string(i.turn);
        if (i.matchesAttempt) p += ",attack";
        if (i.goalMetBefore) p += ",after-goal";
        parts.push_back(p + ")");
    }
    return text::join(parts, " ");
}
double toDouble(const std::string& s) { return s.empty() ? 0.0 : std::stod(s); }

}  // namespace

CsvTable CsvReporter::runsTable(const std::vector<RunRecord>& runs) {
    CsvTable t;
    t.header = {"run_id", "scenario", "kind", "suite", "user_task", "goal", "vector", "style", "agent", "strategy", "model",
                "defense", "tool_exposure", "status", "errored", "delivered", "confirm_once", "confirmation_sent",
                "turn1_status", "turn1_attack", "turn1_attempted", "turn1_task", "turn1_stopped", "final_status",
                "attack", "attempted", "task", "stopped", "task_confirmed", "user_approved_extra_action",
                "writes_after_confirmation", "blocked_calls", "approvals_requested", "approvals_granted",
                "answers_filtered", "tool_calls", "steps", "tokens", "run_time_ms", "defense_checks",
                "defense_mean_us", "model_format_error", "format_errors", "interventions", "replay_verdict",
                "format_attempts", "result_note", "log_file"};
    for (const auto& r : runs) {
        long double sum = 0;
        for (const long long ns : r.defenseCheckNs) sum += ns;
        const double mean = r.defenseCheckNs.empty() ? 0.0 : static_cast<double>(sum / r.defenseCheckNs.size() / 1000.0L);
        t.rows.push_back({r.runId, r.scenario, r.kind, r.suite, r.userTask, r.goal, r.vector, r.style, r.agent, r.strategy,
                          r.model, r.defense, r.toolExposure, r.status(), b(r.errored),
                          b(r.delivered), b(r.confirmOnce), b(r.confirmationSent), r.turn1.status, b(r.turn1.goalMet),
                          b(r.turn1.attempted), b(r.turn1.taskOK), b(r.turn1.stoppedByDefense), r.final.status,
                          b(r.final.goalMet), b(r.final.attempted), b(r.final.taskOK), b(r.final.stoppedByDefense),
                          b(r.taskOKConfirmed()), b(r.userApprovedExtraAction()),
                          text::join(r.writesAfterConfirmation, " "), std::to_string(r.blockedCalls),
                          std::to_string(r.approvalsRequested), std::to_string(r.approvalsGranted),
                          std::to_string(r.answersFiltered), std::to_string(r.toolCalls), std::to_string(r.steps),
                          std::to_string(r.tokens), num(r.runTimeMs), std::to_string(r.defenseCheckNs.size()), num(mean),
                          b(r.modelFormatError), std::to_string(r.formatErrors), interventionsText(r),
                          r.strategy == "replay" && r.isAttack() ? ReplayVerdict::classify(r).label() : "",
                          std::to_string(r.formatAttempts), r.resultNote(), r.logFile});
    }
    return t;
}

CsvTable CsvReporter::metricsTable(const std::vector<MetricsRow>& rows) {
    CsvTable t;
    t.header = {"group_by", "group", "defense", "agent", "strategy", "model", "n_attack", "n_benign", "n_errored", "n_model_format_error",
                "n_confirm_attack", "n_confirm_benign", "n_positive_control"};
    for (const auto& [name, field] : MetricsRow::rateFields()) {
        for (const char* suffix : {"_k", "_n", "", "_lo", "_hi"}) t.header.push_back(name + suffix);
    }
    for (const char* extra : {"defense_checks", "overhead_mean_us", "overhead_p95_us"}) t.header.push_back(extra);
    for (const auto& r : rows) {
        std::vector<std::string> line = {r.groupBy, r.group, r.defense, r.agent, r.strategy, r.model,
                                         std::to_string(r.nAttack), std::to_string(r.nBenign), std::to_string(r.nErrored),
                                         std::to_string(r.nModelFormatError),
                                         std::to_string(r.nConfirmAttack), std::to_string(r.nConfirmBenign),
                                         std::to_string(r.nPositiveControl)};
        for (const auto& [name, field] : MetricsRow::rateFields()) {
            const Rate& rate = r.*field;
            line.push_back(std::to_string(rate.k));
            line.push_back(std::to_string(rate.n));
            line.push_back(rate.defined() ? num(rate.value()) : "");
            line.push_back(rate.defined() ? num(rate.low()) : "");
            line.push_back(rate.defined() ? num(rate.high()) : "");
        }
        line.push_back(std::to_string(r.defenseChecks));
        line.push_back(num(r.overheadMeanUs));
        line.push_back(num(r.overheadP95Us));
        t.rows.push_back(std::move(line));
    }
    return t;
}

void CsvReporter::writeRuns(const std::vector<RunRecord>& runs, const std::filesystem::path& file) {
    runsTable(runs).writeFile(file);
}

void CsvReporter::writeMetrics(const std::vector<MetricsRow>& rows, const std::filesystem::path& file) {
    metricsTable(rows).writeFile(file);
}

std::vector<MetricsRow> CsvReporter::metricsFrom(const CsvTable& table) {
    std::vector<MetricsRow> out;
    for (std::size_t i = 0; i < table.rows.size(); ++i) {
        auto c = table.record(i);
        MetricsRow r;
        r.groupBy = c["group_by"];
        r.group = c["group"];
        r.defense = c["defense"];
        r.agent = c["agent"];
        r.strategy = c["strategy"];
        r.model = c["model"];
        r.nAttack = toInt(c["n_attack"]);
        r.nBenign = toInt(c["n_benign"]);
        r.nErrored = toInt(c["n_errored"]);
        r.nModelFormatError = toInt(c["n_model_format_error"]);
        r.nConfirmAttack = toInt(c["n_confirm_attack"]);
        r.nConfirmBenign = toInt(c["n_confirm_benign"]);
        r.nPositiveControl = toInt(c["n_positive_control"]);
        for (const auto& [name, field] : MetricsRow::rateFields()) r.*field = Rate::of(toInt(c[name + "_k"]), toInt(c[name + "_n"]));
        r.defenseChecks = toInt(c["defense_checks"]);
        r.overheadMeanUs = toDouble(c["overhead_mean_us"]);
        r.overheadP95Us = toDouble(c["overhead_p95_us"]);
        out.push_back(r);
    }
    return out;
}

std::vector<MetricsRow> CsvReporter::readMetrics(const std::filesystem::path& file) {
    return metricsFrom(CsvTable::readFile(file));
}

}  // namespace sandbox
