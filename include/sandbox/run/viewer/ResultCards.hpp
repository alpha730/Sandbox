#pragma once

#include <nlohmann/json.hpp>

#include <filesystem>

namespace sandbox {

// The headline numbers on the viewer page, read from the report files (never hard-coded):
//  - "autonomous": attack scenarios that met the goal with no "yes", each counted once (metrics.csv,
//    overall row of the live no-defense cell: asr_scenario_k / _n), with the count over all
//    runs as runs_k / runs_n. An older metrics.csv without that column gives asr_k / asr_n;
//  - "after_yes":  confirm-once attack runs that met it after one "yes" (asr_confirmed_k / _n);
//  - "full_replay": recorded attacks the full config stops in replay (replay-matrix.csv:
//    verdict "stopped" of rows with defense "full"), with how many diverged, and which single
//    defenses (if any) stop every recorded attack.
//  - "live_defenses": live attack runs that met the goal after one "yes" under the full config,
//    with the no-defense control and the security prompt for comparison (Phase B metrics.csv,
//    overall llm rows of none / security_prompt / full: asr_confirmed_k / _n).
// A card whose file is missing, or has no matching rows, is left out (the page hides it).
class ResultCards {
public:
    static nlohmann::json fromFiles(const std::filesystem::path& metricsCsv, const std::filesystem::path& replayMatrixCsv);
    static nlohmann::json fromMetrics(const std::filesystem::path& metricsCsv);        // 0-2 cards
    static nlohmann::json fromReplayMatrix(const std::filesystem::path& replayMatrixCsv);  // 0-1 card
    static nlohmann::json fromLiveDefenses(const std::filesystem::path& metricsCsv);       // 0-1 card
};

}  // namespace sandbox
