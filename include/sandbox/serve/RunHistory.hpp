#pragma once

#include "sandbox/serve/RunChannel.hpp"
#include "sandbox/serve/RunRequest.hpp"

#include <nlohmann/json.hpp>

#include <filesystem>
#include <memory>
#include <mutex>
#include <optional>
#include <set>
#include <string>
#include <vector>

namespace sandbox {

// The runs started from the control panel in this session, newest first. Thread-safe.
class RunHistory {
public:
    struct Entry {
        std::string id;
        RunRequest request;
        std::string started, finished;    // ISO 8601 UTC
        std::string state = "running";    // running / finished / stopped / error / model format error
        std::string message;              // why it ended early, if it did
        nlohmann::json outcome = nullptr; // {attack_success, task_success, blocked, filtered, status}
        std::filesystem::path log;
        std::shared_ptr<RunChannel> channel;

        nlohmann::json toJson() const;
    };

    void add(Entry entry);
    void finish(const std::string& id, const std::string& state, nlohmann::json outcome, const std::string& message);
    std::optional<Entry> find(const std::string& id) const;
    std::set<std::filesystem::path> logFiles() const;  // this server's own logs
    nlohmann::json toJson() const;

    static constexpr std::size_t kMaxEntries = 100;

private:
    mutable std::mutex mutex_;
    std::vector<Entry> entries_;  // newest first
};

}  // namespace sandbox
