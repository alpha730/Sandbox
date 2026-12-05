#include "sandbox/serve/SseEventStream.hpp"

#include "sandbox/run/viewer/ViewerExporter.hpp"

#include <cmath>

namespace sandbox {

using nlohmann::json;

SseEventStream::SseEventStream(RunChannel& channel, const std::string& canary, const std::string& task, bool stopAtFirstBlock,
                               std::function<void()> onCut)
    : channel_(channel), builder_(canary, stopAtFirstBlock), onCut_(std::move(onCut)) {
    if (!task.empty()) {
        builder_.seedTask(task);
        channel_.append("step", {{"index", 0}, {"step", builder_.steps().front()->toJson()}});
    }
}

std::string SseEventStream::waitText(const json& wait) {
    const double ms = wait.contains("wait_ms") && wait["wait_ms"].is_number() ? wait["wait_ms"].get<double>() : 0.0;
    const long long seconds = static_cast<long long>(std::ceil(ms / 1000.0));
    const std::string reason = wait.contains("reason") && wait["reason"].is_string() ? wait["reason"].get<std::string>() : "rate limit";
    return "waiting for Groq: " + reason + ", about " + std::to_string(seconds < 1 ? 1 : seconds) + "s";
}

void SseEventStream::onEvent(const Event& event) {
    const json& d = event.payload;
    switch (event.type) {
        case EventType::RateLimitWait: status(waitText(d)); return;
        case EventType::ModelCheck:
            status(d.value("found", false) ? "model check: " + d.value("model", std::string()) + " is available"
                                           : "model check failed for " + d.value("model", std::string()));
            return;
        case EventType::LLMRequest:
            provider_ = d.value("provider", std::string());
            status(provider_ == "replay" ? "replaying the recorded reply" : "waiting for the model's reply");
            break;
        default: break;
    }
    builder_.add(event.toJson());
    const int touched = builder_.lastTouched();
    if (touched >= 0) channel_.append("step", {{"index", touched}, {"step", builder_.steps()[static_cast<std::size_t>(touched)]->toJson()}});
    if (builder_.stopped() && !cutAnnounced_) {
        cutAnnounced_ = true;
        status("the replay diverged at its first block: the recorded replies after it are not evidence, so the rest is skipped");
        if (onCut_) onCut_();
    }
    if (event.type == EventType::RunFinished) {
        channel_.append("outcome", {{"outcome", ViewerExporter::outcomeOf(d, builder_.tokens(), builder_.stopped()).toJson()},
                                    {"status", d.value("status", std::string())},
                                    {"errored", d.value("errored", false)},
                                    {"failure_reason", d.value("failure_reason", std::string())},
                                    {"cut_at_block", builder_.stopped()}});
    }
}

}  // namespace sandbox
