#pragma once

#include <nlohmann/json.hpp>

#include <chrono>
#include <condition_variable>
#include <cstddef>
#include <mutex>
#include <string>
#include <vector>

namespace sandbox {

// The Server-Sent Events of one run, kept in order so any number of page connections can read
// them, also after the run ended (a reopened page, a reconnect with Last-Event-ID). Thread-safe:
// the run's worker appends, HTTP threads read.
class RunChannel {
public:
    // Appends one SSE frame ("id: <n>\nevent: <event>\ndata: <json>\n\n"); returns its id.
    std::size_t append(const std::string& event, const nlohmann::json& data);
    void close();  // no more frames; readers finish once they have read everything

    // Copies the frames from index `from` on into `out`, waiting up to `timeout` if there are
    // none yet. Returns false once the channel is closed and `out` holds the last frames.
    bool waitFrom(std::size_t from, std::vector<std::string>& out, std::chrono::milliseconds timeout) const;

    std::size_t size() const;
    bool closed() const;

    // One SSE frame. The data is one line of JSON (newlines inside strings are escaped by the
    // JSON encoder), so log text can never start a new SSE field or end the event early.
    static std::string frame(std::size_t id, const std::string& event, const nlohmann::json& data);

private:
    mutable std::mutex mutex_;
    mutable std::condition_variable changed_;
    std::vector<std::string> frames_;
    bool closed_ = false;
};

}  // namespace sandbox
