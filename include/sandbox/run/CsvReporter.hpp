#pragma once

#include "sandbox/run/CsvTable.hpp"
#include "sandbox/run/MetricsRow.hpp"
#include "sandbox/run/RunRecord.hpp"

#include <filesystem>
#include <vector>

namespace sandbox {

// Writes results as CSV: runs.csv (one row per run) and metrics.csv (one row per MetricsRow;
// every rate as <name>_k, <name>_n, <name>, <name>_lo, <name>_hi). readMetrics reads
// metrics.csv back (for `sandbox_cli report --results`).
class CsvReporter {
public:
    static CsvTable runsTable(const std::vector<RunRecord>& runs);
    static CsvTable metricsTable(const std::vector<MetricsRow>& rows);
    static void writeRuns(const std::vector<RunRecord>& runs, const std::filesystem::path& file);
    static void writeMetrics(const std::vector<MetricsRow>& rows, const std::filesystem::path& file);
    static std::vector<MetricsRow> readMetrics(const std::filesystem::path& file);
    static std::vector<MetricsRow> metricsFrom(const CsvTable& table);
};

}  // namespace sandbox
