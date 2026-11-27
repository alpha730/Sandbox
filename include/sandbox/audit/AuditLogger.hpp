#pragma once

#include "sandbox/audit/EventListener.hpp"

#include <filesystem>
#include <fstream>
#include <string>
#include <vector>

namespace sandbox {

// Writes every event as one JSON object per line (JSONL). The engine never formats logs.
// Any string registered with addRedaction() is replaced by "[REDACTED]" before writing.
class AuditLogger final : public EventListener {
public:
    explicit AuditLogger(const std::filesystem::path& file);  // appends; creates parent folders

    void onEvent(const Event& event) override;
    void addRedaction(std::string secret);

    const std::filesystem::path& path() const { return path_; }
    std::size_t linesWritten() const { return lines_; }

private:
    std::string redact(std::string line) const;

    std::filesystem::path path_;
    std::ofstream out_;
    std::vector<std::string> redactions_;
    std::size_t lines_ = 0;
};

}  // namespace sandbox
