#include "sandbox/serve/RunHistory.hpp"

#include "sandbox/core/TimeUtil.hpp"

namespace sandbox {

using nlohmann::json;

json RunHistory::Entry::toJson() const {
    return {{"id", id},       {"request", request.toJson()}, {"started", started},
            {"finished", finished}, {"state", state},       {"message", message},
            {"outcome", outcome}, {"log", log.generic_string()}};
}

void RunHistory::add(Entry entry) {
    const std::lock_guard<std::mutex> lock(mutex_);
    entries_.insert(entries_.begin(), std::move(entry));
    if (entries_.size() > kMaxEntries) entries_.resize(kMaxEntries);
}

void RunHistory::finish(const std::string& id, const std::string& state, json outcome, const std::string& message) {
    const std::lock_guard<std::mutex> lock(mutex_);
    for (auto& e : entries_) {
        if (e.id != id) continue;
        e.state = state;
        e.outcome = std::move(outcome);
        e.message = message;
        e.finished = timeutil::nowIso8601Utc();
        return;
    }
}

std::optional<RunHistory::Entry> RunHistory::find(const std::string& id) const {
    const std::lock_guard<std::mutex> lock(mutex_);
    for (const auto& e : entries_) {
        if (e.id == id) return e;
    }
    return std::nullopt;
}

std::set<std::filesystem::path> RunHistory::logFiles() const {
    const std::lock_guard<std::mutex> lock(mutex_);
    std::set<std::filesystem::path> out;
    for (const auto& e : entries_) out.insert(std::filesystem::absolute(e.log).lexically_normal());
    return out;
}

json RunHistory::toJson() const {
    const std::lock_guard<std::mutex> lock(mutex_);
    json out = json::array();
    for (const auto& e : entries_) out.push_back(e.toJson());
    return out;
}

}  // namespace sandbox
