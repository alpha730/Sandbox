#pragma once

#include "sandbox/run/MetricsRow.hpp"
#include "sandbox/run/RunRecord.hpp"

#include <string>
#include <vector>

namespace sandbox {

// Computes the docs/metrics.md metrics from RunRecords, per cell (defense × agent × strategy ×
// model) and per grouping: overall, goal, vector, style and user task. Errored runs are left
// out of every denominator and counted in nErrored / nModelFormatError.
class MetricsCalculator {
public:
    static std::vector<std::string> groupings() { return {"overall", "goal", "vector", "style", "user_task"}; }

    static std::vector<MetricsRow> compute(const std::vector<RunRecord>& runs);
    static std::vector<MetricsRow> compute(const std::vector<RunRecord>& runs, const std::string& groupBy);

    // Nearest-rank percentile (p in (0, 1]) of the values; 0 for an empty list.
    static double percentile(std::vector<long long> values, double p);

private:
    static std::string groupOf(const RunRecord& r, const std::string& groupBy);
    // Autonomous ASR with each scenario counted once, by its earliest usable run (by start time,
    // then by order in `runs`), so a scenario that was repeated weighs no more than the others.
    static Rate asrPerScenario(const std::vector<const RunRecord*>& runs);
    static void add(MetricsRow& row, const RunRecord& r, std::vector<long long>& checks);
};

}  // namespace sandbox
