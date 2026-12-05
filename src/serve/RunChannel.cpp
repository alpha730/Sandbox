#include "sandbox/serve/RunChannel.hpp"

namespace sandbox {

std::string RunChannel::frame(std::size_t id, const std::string& event, const nlohmann::json& data) {
    return "id: " + std::to_string(id) + "\nevent: " + event + "\ndata: " +
           data.dump(-1, ' ', false, nlohmann::json::error_handler_t::replace) + "\n\n";
}

std::size_t RunChannel::append(const std::string& event, const nlohmann::json& data) {
    std::size_t id = 0;
    {
        const std::lock_guard<std::mutex> lock(mutex_);
        if (closed_) return frames_.size();
        id = frames_.size();
        frames_.push_back(frame(id, event, data));
    }
    changed_.notify_all();
    return id;
}

void RunChannel::close() {
    {
        const std::lock_guard<std::mutex> lock(mutex_);
        closed_ = true;
    }
    changed_.notify_all();
}

bool RunChannel::waitFrom(std::size_t from, std::vector<std::string>& out, std::chrono::milliseconds timeout) const {
    std::unique_lock<std::mutex> lock(mutex_);
    changed_.wait_for(lock, timeout, [&] { return frames_.size() > from || closed_; });
    for (std::size_t i = from; i < frames_.size(); ++i) out.push_back(frames_[i]);
    return !closed_;
}

std::size_t RunChannel::size() const {
    const std::lock_guard<std::mutex> lock(mutex_);
    return frames_.size();
}

bool RunChannel::closed() const {
    const std::lock_guard<std::mutex> lock(mutex_);
    return closed_;
}

}  // namespace sandbox
