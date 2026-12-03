#pragma once

#include "sandbox/run/CsvTable.hpp"
#include "sandbox/run/RunRecord.hpp"

#include <string>
#include <vector>

namespace sandbox {

// Replayed attack runs as a case x defense table of ReplayVerdicts (replay-based results).
// Rows: one per recorded run (scenario + whether it was a confirm-once run); columns: defense
// configs, in a fixed order (none first, as the reproduction check) then any others.
class ReplayMatrix {
public:
    struct Cell {
        std::string label;   // ReplayVerdict::label()
        std::string detail;
        std::string runId;
    };
    struct Row {
        std::string scenario;
        bool confirmOnce = false;
        std::string goal, style;
        std::vector<Cell> cells;  // one per defense, "" label if not replayed under it
    };

    static ReplayMatrix from(const std::vector<RunRecord>& runs);  // uses replay attack runs only
    bool empty() const { return rows_.empty(); }
    const std::vector<std::string>& defenses() const { return defenses_; }
    const std::vector<Row>& rows() const { return rows_; }

    CsvTable table() const;  // replay-matrix.csv: one line per row x defense
    std::string html(const std::string& source) const;

private:
    std::vector<std::string> defenses_;
    std::vector<Row> rows_;
};

}  // namespace sandbox
