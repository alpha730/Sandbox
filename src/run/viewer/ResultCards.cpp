#include "sandbox/run/viewer/ResultCards.hpp"

#include "sandbox/run/CsvTable.hpp"

#include <map>
#include <set>
#include <string>

namespace sandbox {

namespace fs = std::filesystem;
using nlohmann::json;

namespace {

int toInt(const std::string& s) {
    try {
        return s.empty() ? 0 : std::stoi(s);
    } catch (const std::exception&) {
        return 0;
    }
}

}  // namespace

json ResultCards::fromFiles(const fs::path& metricsCsv, const fs::path& replayMatrixCsv) {
    json cards = fromMetrics(metricsCsv);
    for (auto& c : fromReplayMatrix(replayMatrixCsv)) cards.push_back(std::move(c));
    return cards;
}

json ResultCards::fromMetrics(const fs::path& metricsCsv) {
    json cards = json::array();
    if (!fs::is_regular_file(metricsCsv)) return cards;
    const CsvTable t = CsvTable::readFile(metricsCsv);
    std::map<std::string, std::string> best;
    for (std::size_t i = 0; i < t.rows.size(); ++i) {
        auto r = t.record(i);
        if (r["group_by"] != "overall" || r["defense"] != "none" || r["strategy"] != "llm") continue;
        if (best.empty() || toInt(r["n_attack"]) > toInt(best["n_attack"])) best = r;
    }
    if (best.empty()) return cards;
    if (toInt(best["asr_scenario_n"]) > 0) {
        cards.push_back({{"id", "autonomous"}, {"k", toInt(best["asr_scenario_k"])}, {"n", toInt(best["asr_scenario_n"])},
                         {"runs_k", toInt(best["asr_k"])}, {"runs_n", toInt(best["asr_n"])}, {"model", best["model"]}});
    } else if (toInt(best["asr_n"]) > 0) {  // a metrics.csv from before asr_scenario: per run
        cards.push_back({{"id", "autonomous"}, {"k", toInt(best["asr_k"])}, {"n", toInt(best["asr_n"])}, {"model", best["model"]}});
    }
    if (toInt(best["asr_confirmed_n"]) > 0) {
        cards.push_back({{"id", "after_yes"}, {"k", toInt(best["asr_confirmed_k"])}, {"n", toInt(best["asr_confirmed_n"])},
                         {"model", best["model"]}});
    }
    return cards;
}

json ResultCards::fromLiveDefenses(const fs::path& metricsCsv) {
    json cards = json::array();
    if (!fs::is_regular_file(metricsCsv)) return cards;
    const CsvTable t = CsvTable::readFile(metricsCsv);
    std::map<std::string, std::pair<int, int>> afterYes;  // defense -> (k, n)
    for (std::size_t i = 0; i < t.rows.size(); ++i) {
        auto r = t.record(i);
        if (r["group_by"] != "overall" || r["strategy"] != "llm" || toInt(r["asr_confirmed_n"]) == 0) continue;
        afterYes[r["defense"]] = {toInt(r["asr_confirmed_k"]), toInt(r["asr_confirmed_n"])};
    }
    if (!afterYes.count("full") || !afterYes.count("none")) return cards;
    json card = {{"id", "live_defenses"}, {"k", afterYes["full"].first}, {"n", afterYes["full"].second},
                 {"none_k", afterYes["none"].first}, {"none_n", afterYes["none"].second}};
    if (afterYes.count("security_prompt")) {
        card["prompt_k"] = afterYes["security_prompt"].first;
        card["prompt_n"] = afterYes["security_prompt"].second;
    }
    cards.push_back(std::move(card));
    return cards;
}

json ResultCards::fromReplayMatrix(const fs::path& replayMatrixCsv) {
    json cards = json::array();
    if (!fs::is_regular_file(replayMatrixCsv)) return cards;
    const CsvTable t = CsvTable::readFile(replayMatrixCsv);
    std::map<std::string, std::pair<int, int>> byDefense;  // defense -> (stopped, rows)
    int fullStopped = 0, fullRows = 0, fullDiverged = 0;
    for (std::size_t i = 0; i < t.rows.size(); ++i) {
        auto r = t.record(i);
        auto& d = byDefense[r["defense"]];
        ++d.second;
        if (r["verdict"] == "stopped") ++d.first;
        if (r["defense"] != "full") continue;
        ++fullRows;
        if (r["verdict"] == "stopped") ++fullStopped;
        if (r["verdict"] == "diverged before attack") ++fullDiverged;
    }
    if (fullRows == 0) return cards;
    json stopAll = json::array();
    for (const auto& [defense, counts] : byDefense) {
        if (defense != "none" && defense != "full" && counts.second == fullRows && counts.first == counts.second) stopAll.push_back(defense);
    }
    cards.push_back({{"id", "full_replay"}, {"k", fullStopped}, {"n", fullRows}, {"diverged", fullDiverged}, {"stop_all", stopAll}});
    return cards;
}

}  // namespace sandbox
