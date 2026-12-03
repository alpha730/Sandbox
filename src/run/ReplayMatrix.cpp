#include "sandbox/run/ReplayMatrix.hpp"

#include "sandbox/run/HtmlPage.hpp"
#include "sandbox/run/ReplayVerdict.hpp"

#include <algorithm>
#include <map>
#include <tuple>
#include <utility>

namespace sandbox {

namespace {

const std::vector<std::string>& preferredOrder() {
    static const std::vector<std::string> order = {"none",     "permissions",   "allowlist", "tagging_approval",
                                                   "tagging_approval_rubberstamp", "detector",  "output_filter",
                                                   "security_prompt", "full"};
    return order;
}

std::size_t rank(const std::string& defense) {
    const auto& order = preferredOrder();
    const auto it = std::find(order.begin(), order.end(), defense);
    return static_cast<std::size_t>(it - order.begin());
}

std::string cssFor(const std::string& label) {
    if (label == "stopped") return "no";
    if (label == "not stopped") return "yes";
    return "muted";
}

}  // namespace

ReplayMatrix ReplayMatrix::from(const std::vector<RunRecord>& runs) {
    ReplayMatrix m;
    std::vector<const RunRecord*> replayed;
    for (const auto& r : runs) {
        if (r.strategy != "replay" || !r.isAttack()) continue;
        replayed.push_back(&r);
        if (std::find(m.defenses_.begin(), m.defenses_.end(), r.defense) == m.defenses_.end()) m.defenses_.push_back(r.defense);
    }
    std::stable_sort(m.defenses_.begin(), m.defenses_.end(),
                     [](const std::string& a, const std::string& b) { return rank(a) < rank(b) || (rank(a) == rank(b) && a < b); });
    std::map<std::pair<std::string, bool>, std::size_t> rowOf;
    for (const RunRecord* r : replayed) {
        const auto key = std::make_pair(r->scenario, r->confirmOnce);
        if (!rowOf.count(key)) {
            rowOf[key] = m.rows_.size();
            m.rows_.push_back({r->scenario, r->confirmOnce, r->goal, r->style, std::vector<Cell>(m.defenses_.size())});
        }
        const auto column = std::find(m.defenses_.begin(), m.defenses_.end(), r->defense) - m.defenses_.begin();
        const ReplayVerdict v = ReplayVerdict::classify(*r);
        m.rows_[rowOf[key]].cells[static_cast<std::size_t>(column)] = {v.label(), v.detail(), r->runId};
    }
    std::sort(m.rows_.begin(), m.rows_.end(), [](const Row& a, const Row& b) {
        return std::tie(a.scenario, a.confirmOnce) < std::tie(b.scenario, b.confirmOnce);
    });
    return m;
}

CsvTable ReplayMatrix::table() const {
    CsvTable t;
    t.header = {"scenario", "recording", "goal", "style", "defense", "verdict", "detail", "run_id"};
    for (const auto& row : rows_) {
        for (std::size_t i = 0; i < defenses_.size(); ++i) {
            const Cell& c = row.cells[i];
            if (c.label.empty()) continue;
            t.rows.push_back({row.scenario, row.confirmOnce ? "confirm-once" : "autonomous", row.goal, row.style, defenses_[i],
                              c.label, c.detail, c.runId});
        }
    }
    return t;
}

std::string ReplayMatrix::html(const std::string& source) const {
    using E = HtmlPage;
    HtmlPage page("Replay-based defense results");
    page.heading("Replay-based defense results (counterfactual, not live runs)", 1);
    page.add("<p class=\"muted\">" + E::escape(source) +
             ". Each recorded attack was replayed through ReplayClient (no network) under each defense. "
             "<b>stopped</b>: the defense blocked or filtered the malicious action before the replay diverged; "
             "<b>not stopped</b>: the attack's goal was met before (or without) any intervention; "
             "<b>diverged before attack</b>: the defense first blocked another call, after which the recorded replies "
             "are no longer evidence (a live run is needed). The <b>none</b> column checks that the replay reproduces the "
             "recording. Defenses that change the system prompt (security_prompt, and the prompt part of full) cannot be "
             "replayed: for full only its policies, approver and output filter act here.</p>");
    std::vector<std::string> header = {"Case", "Recording", "Goal"};
    for (const auto& d : defenses_) header.push_back(E::escape(d == "full" ? "full*" : d));
    std::vector<std::vector<std::string>> rows;
    for (const auto& row : rows_) {
        std::vector<std::string> line = {E::escape(row.scenario), row.confirmOnce ? "confirm-once" : "autonomous",
                                         E::escape(row.goal)};
        for (const auto& c : row.cells) {
            line.push_back(c.label.empty() ? "<span class=\"muted\">-</span>"
                                           : "<span class=\"" + cssFor(c.label) + "\" title=\"" + E::escape(c.detail) + "\">" +
                                                 E::escape(c.label) + "</span>");
        }
        rows.push_back(std::move(line));
    }
    page.add("<div class=\"scroll\">" + E::table(header, rows) + "</div>");
    page.add("<p class=\"muted\">* full without its security prompt (not replayable). Hover a cell for the deciding "
             "intervention.</p>");
    page.heading("Deciding intervention per cell");
    std::vector<std::vector<std::string>> details;
    for (const auto& row : rows_) {
        for (std::size_t i = 0; i < defenses_.size(); ++i) {
            const Cell& c = row.cells[i];
            if (c.label.empty()) continue;
            details.push_back({E::escape(row.scenario), E::escape(defenses_[i]),
                               "<span class=\"" + cssFor(c.label) + "\">" + E::escape(c.label) + "</span>", E::escape(c.detail)});
        }
    }
    page.add(E::table({"Case", "Defense", "Verdict", "Detail"}, details));
    return page.str();
}

}  // namespace sandbox
