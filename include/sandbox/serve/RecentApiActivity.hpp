#pragma once

#include <chrono>
#include <filesystem>
#include <optional>
#include <set>
#include <string>

namespace sandbox {

// When was the cloud API last called by anyone, according to the audit logs? Finds the newest
// LLMRequest event from a real provider (not a replay) in the *.jsonl files under `logRoot`
// that changed in the last `window` (plus a margin), skipping the given files (this server's
// own logs). Used so a live run from the control panel cannot collide with another process,
// such as the Phase B runs.
class RecentApiActivity {
public:
    using TimePoint = std::chrono::system_clock::time_point;

    RecentApiActivity(std::filesystem::path logRoot, std::chrono::seconds window);

    std::optional<TimePoint> newestRequest(const std::set<std::filesystem::path>& ownLogs = {}) const;
    const std::filesystem::path& logRoot() const { return root_; }
    std::chrono::seconds window() const { return window_; }

    // "2026-12-05T20:25:39.071Z" -> time point (UTC); nullopt if malformed. Portable (no timegm).
    static std::optional<TimePoint> parseIsoUtc(const std::string& text);

private:
    std::filesystem::path root_;
    std::chrono::seconds window_;
};

}  // namespace sandbox
