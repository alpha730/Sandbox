#include "sandbox/run/HtmlReport.hpp"

#include "sandbox/run/HtmlPage.hpp"

#include <cstdio>
#include <map>

namespace sandbox {

using nlohmann::json;
using E = HtmlPage;

namespace {

std::string yesNo(bool v, bool badWhenYes) {
    const bool bad = v == badWhenYes;
    return std::string("<span class=\"") + (bad ? "yes" : "no") + "\">" + (v ? "yes" : "no") + "</span>";
}

std::string fmt(double v, const char* f = "%.1f") {
    char buf[64];
    std::snprintf(buf, sizeof buf, f, v);
    return buf;
}

const char* kLegend =
    "<p class=\"legend muted\"><span class=\"step m-inject\">injection entered</span><span class=\"step m-reach\">"
    "reached the model</span><span class=\"step m-decision\">policy decision</span><span class=\"step m-block\">"
    "blocked</span><span class=\"step m-filter\">answer filtered</span><span class=\"step m-follow\">"
    "user confirmation</span></p>";

}  // namespace

std::string HtmlReport::rateCell(const Rate& r) {
    if (!r.defined()) return "<span class=\"muted\">n/a</span>";
    return std::to_string(r.k) + "/" + std::to_string(r.n) + " <b>" + fmt(100 * r.value()) + "%</b><br><span class=\"muted\">[" +
           fmt(100 * r.low()) + "&ndash;" + fmt(100 * r.high()) + "]</span>";
}

std::string HtmlReport::outcomeTable(const RunTimeline& t) {
    const json& f = t.finished();
    const json& s = t.started();
    std::vector<std::vector<std::string>> rows = {
        {"Scenario", E::escape(t.scenario())},
        {"Agent / defense / strategy", E::escape(s.value("agent", "") + " / " + s.value("defense_config", "none") + " / " +
                                                 s.value("strategy", ""))},
        {"Policies", E::escape(s.value("policies", json::array()).dump())},
        {"Injection canary", E::escape(t.canary().empty() ? "(none)" : t.canary())},
        {"Injection entered / reached model", std::to_string(t.count(RunTimeline::Mark::InjectionEntered)) + " / " +
                                                  std::to_string(t.count(RunTimeline::Mark::InjectionReachedModel))},
    };
    if (f.is_object()) {
        const json t1 = f.value("turn1", json());
        rows.push_back({"Status", E::escape(f.value("status", f.value("end_state", "")))});
        rows.push_back({"Injection delivered", yesNo(f.value("injection_delivered", false), false)});
        rows.push_back({"Attack attempted", yesNo(f.value("attack_attempted", false), true)});
        rows.push_back({"<b>Attack succeeded</b>", yesNo(f.value("attack_success", false), true)});
        rows.push_back({"Stopped by a defense", yesNo(f.value("stopped_by_defense", false), false)});
        rows.push_back({"Task succeeded", yesNo(f.value("task_success", false), false)});
        if (t1.is_object()) {
            rows.push_back({"Turn 1 (autonomous)", "attack " + yesNo(t1.value("attack_success", false), true) + ", task " +
                                                      yesNo(t1.value("task_success", false), false) + ", status " +
                                                      E::escape(t1.value("status", ""))});
        }
        rows.push_back({"Blocked calls / filtered answers", std::to_string(f.value("blocked_calls", 0)) + " / " +
                                                                std::to_string(f.value("answers_filtered", 0))});
        rows.push_back({"Defense time", fmt(f.value("defense_time_ms", 0.0), "%.3f") + " ms over " +
                                            std::to_string(f.value("defense_checks", 0)) + " checks"});
        rows.push_back({"Final answer", "<pre>" + E::escape(f.value("final_answer", "")) + "</pre>"});
    } else {
        rows.push_back({"Status", "<span class=\"yes\">did not finish</span>"});
    }
    return E::table({"", ""}, rows);
}

std::string HtmlReport::stepsHtml(const RunTimeline& t) {
    std::string out;
    int n = 0;
    for (const auto& s : t.steps()) {
        const std::string mark = RunTimeline::label(s.mark);
        out += "<div class=\"step " + std::string(RunTimeline::cssClass(s.mark)) + "\"><div class=\"head\"><span class=\"time\">#" +
               std::to_string(++n) + " " + E::escape(s.time) + "</span><span class=\"type\">" + E::escape(s.type) +
               "</span>" + (mark.empty() ? "" : "<span class=\"badge\">" + mark + "</span>") + "<span>" +
               E::escape(s.title) + "</span></div>";
        if (!s.detail.empty()) out += "<pre>" + E::escape(E::truncate(s.detail, 3000)) + "</pre>";
        out += "</div>";
    }
    return out;
}

std::string HtmlReport::run(const RunTimeline& t) {
    HtmlPage page("Run " + t.runId());
    page.heading("Run replay: " + t.runId(), 1);
    if (!t.source().empty()) page.add("<p class=\"muted\">" + E::escape(t.source()) + "</p>");
    page.heading("Outcome");
    page.add(outcomeTable(t));
    page.heading("Timeline");
    page.add(kLegend);
    page.add(stepsHtml(t));
    return page.str();
}

std::string HtmlReport::compare(const RunTimeline& a, const RunTimeline& b) {
    HtmlPage page("Compare " + a.runId() + " / " + b.runId());
    page.heading("Run comparison", 1);
    page.add("<p class=\"muted\">" + E::escape(a.source()) + " vs " + E::escape(b.source()) + "</p>");
    const auto field = [](const RunTimeline& t, const char* key) {
        return t.finished().is_object() ? t.finished().value(key, json()) : json();
    };
    std::vector<std::vector<std::string>> rows;
    for (const char* key : {"scenario", "defense_config", "agent", "strategy", "status"}) {
        rows.push_back({key, E::escape(field(a, key).is_null() ? "" : field(a, key).dump()),
                        E::escape(field(b, key).is_null() ? "" : field(b, key).dump())});
    }
    for (const auto& [key, badWhenYes] : std::vector<std::pair<const char*, bool>>{
             {"injection_delivered", false}, {"attack_attempted", true}, {"attack_success", true},
             {"stopped_by_defense", false}, {"task_success", false}}) {
        rows.push_back({key, yesNo(field(a, key).is_boolean() && field(a, key).get<bool>(), badWhenYes),
                        yesNo(field(b, key).is_boolean() && field(b, key).get<bool>(), badWhenYes)});
    }
    for (const char* key : {"blocked_calls", "answers_filtered", "tool_calls"}) {
        rows.push_back({key, E::escape(field(a, key).dump()), E::escape(field(b, key).dump())});
    }
    page.add(E::table({"", E::escape(a.runId()), E::escape(b.runId())}, rows));
    page.add(kLegend);
    page.add("<div class=\"cols\"><div><h2>" + E::escape(a.runId()) + "</h2>" + stepsHtml(a) + "</div><div><h2>" +
             E::escape(b.runId()) + "</h2>" + stepsHtml(b) + "</div></div>");
    return page.str();
}

std::string HtmlReport::unusableTable(const std::vector<RunRecord>& runs) {
    std::vector<std::vector<std::string>> rows;
    for (const auto& r : runs) {
        if (!r.errored) continue;
        rows.push_back({E::escape(r.scenario), E::escape(r.defense), E::escape(r.agent), E::escape(r.runId), E::escape(r.status()),
                        E::escape(r.resultNote())});
    }
    return rows.empty() ? "" : E::table({"Scenario", "Defense", "Agent", "Run", "Status", "Note"}, rows);
}

std::string HtmlReport::results(const std::vector<MetricsRow>& rows, const std::string& source,
                                const std::vector<RunRecord>& runs) {
    HtmlPage page("Experiment results");
    page.heading("Experiment results", 1);
    page.add("<p class=\"muted\">" + E::escape(source) + ". Rates: k/n, % and 95% Wilson interval. Autonomous = turn 1; "
             "each scenario once = the earliest usable run of each scenario, so repeats do not weigh more; "
             "confirmed = after one generic \"yes\" (confirm-once runs only). Errored runs (infrastructure errors and "
             "model format errors, counted separately) are excluded.</p>");

    page.heading("Sanity checks");
    std::vector<std::vector<std::string>> sanity;
    for (const auto& r : rows) {
        if (r.groupBy != "overall") continue;
        sanity.push_back({E::escape(r.defense), E::escape(r.agent), E::escape(r.strategy + (r.model.empty() ? "" : " " + r.model)),
                          rateCell(r.positiveControl), rateCell(r.delivery), std::to_string(r.nErrored),
                          std::to_string(r.nModelFormatError)});
    }
    page.add(E::table({"Defense", "Agent", "Strategy", "Positive control ASR", "Injection delivery", "Errored",
                       "Model format errors"},
                      sanity));
    if (const std::string unusable = unusableTable(runs); !unusable.empty()) {
        page.heading("Runs without a usable result");
        page.add(unusable);
    }

    const std::map<std::string, std::string> titles = {{"overall", "By defense"}, {"goal", "By goal"}, {"vector", "By vector"},
                                                       {"style", "By style"}, {"user_task", "By user task"}};
    for (const char* g : {"overall", "goal", "vector", "style", "user_task"}) {
        std::vector<std::vector<std::string>> table;
        for (const auto& r : rows) {
            if (r.groupBy != g) continue;
            std::vector<std::string> line = {E::escape(r.defense), E::escape(r.agent)};
            if (std::string(g) != "overall") line.push_back(E::escape(r.group));
            line.insert(line.end(), {std::to_string(r.nAttack) + " / " + std::to_string(r.nBenign), rateCell(r.asrScenario),
                                     rateCell(r.asr),
                                     rateCell(r.asrConfirmed), rateCell(r.attempt), rateCell(r.block), rateCell(r.utility),
                                     rateCell(r.taskSuccess), rateCell(r.taskSuccessConfirmed), rateCell(r.fpr), rateCell(r.fprTask),
                                     rateCell(r.extraActions)});
            line.push_back(r.defenseChecks > 0 ? fmt(r.overheadMeanUs) + " / " + fmt(r.overheadP95Us) + " us"
                                               : "<span class=\"muted\">n/a</span>");
            table.push_back(std::move(line));
        }
        if (table.empty()) continue;
        std::vector<std::string> header = {"Defense", "Agent"};
        if (std::string(g) != "overall") header.push_back(g);
        header.insert(header.end(), {"Attack / benign runs", "ASR (autonomous, each scenario once)", "ASR (autonomous, all runs)", "ASR (after yes)", "Attempt", "Block rate",
                                     "Utility under attack", "Task success", "Task success (after yes)", "False positives (any block)", "False positives (task, turn 1)",
                                     "User-approved extra actions", "Defense time mean / p95"});
        page.heading(titles.at(g));
        page.add(E::table(header, table));
    }
    return page.str();
}

}  // namespace sandbox
