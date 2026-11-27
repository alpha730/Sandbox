#pragma once

#include "sandbox/run/RunRecord.hpp"

#include <nlohmann/json.hpp>

#include <filesystem>
#include <vector>

namespace sandbox {

// Reads audit logs (JSONL) back into RunRecords: one record per RunFinished event, plus what
// only the events show (tokens, model, writes after the confirmation). Tolerates older logs:
// missing fields take their defaults. Never writes.
class LogReader {
public:
    static std::vector<nlohmann::json> events(const std::filesystem::path& file);  // skips bad lines
    static std::vector<RunRecord> readFile(const std::filesystem::path& file);
    // Files and folders (every *.jsonl below a folder, recursively, sorted).
    static std::vector<RunRecord> readAll(const std::vector<std::filesystem::path>& paths);
    // The log has a RunFinished event of a run that did not error (resume: skip this run).
    static bool isFinished(const std::filesystem::path& file);
    static RunRecord fromSummary(const nlohmann::json& summary);
};

}  // namespace sandbox
