#include "sandbox/llm/ReplayClient.hpp"

#include "sandbox/llm/ChatFormat.hpp"
#include "sandbox/llm/LLMError.hpp"

#include <fstream>
#include <stdexcept>

namespace sandbox {

using nlohmann::json;

ReplayClient::ReplayClient(std::vector<json> responseBodies, std::string model)
    : bodies_(std::move(responseBodies)), model_(std::move(model)) {}

std::vector<json> ReplayClient::repliesFromLogLines(const std::vector<std::string>& lines, const std::string& runId) {
    std::vector<json> bodies;
    for (const auto& line : lines) {
        const json event = json::parse(line, nullptr, false);
        if (event.is_discarded() || event.value("type", "") != "LLMResponse") continue;
        if (!runId.empty() && event.value("run_id", "") != runId) continue;
        const json& data = event.at("data");
        if (data.value("status", 0) == 200 && data.contains("body")) bodies.push_back(data.at("body"));
    }
    return bodies;
}

std::unique_ptr<ReplayClient> ReplayClient::fromAuditLog(const std::filesystem::path& file, const std::string& runId) {
    std::ifstream in(file, std::ios::binary);
    if (!in) throw std::runtime_error("cannot open replay log " + file.generic_string());
    std::vector<std::string> lines;
    for (std::string line; std::getline(in, line);) lines.push_back(line);
    auto bodies = repliesFromLogLines(lines, runId);
    if (bodies.empty()) throw std::runtime_error("no recorded model replies in " + file.generic_string());
    return std::make_unique<ReplayClient>(std::move(bodies), "replay:" + file.filename().string());
}

LLMResponse ReplayClient::complete(const std::vector<Message>& messages, const std::vector<json>& tools) {
    if (events_ != nullptr) {
        events_->publish(EventType::LLMRequest, {{"provider", "replay"}, {"model", model_}, {"attempt", 1},
                                                 {"body", ChatFormat::buildRequest({model_, 0.0, std::nullopt}, messages, tools)}});
    }
    if (next_ >= bodies_.size()) {
        throw LLMError("ReplayClient: the run asked for more replies than were recorded (" +
                       std::to_string(bodies_.size()) + "); the replayed run has diverged");
    }
    const json& body = bodies_[next_++];
    if (events_ != nullptr) {
        events_->publish(EventType::LLMResponse,
                         {{"provider", "replay"}, {"requested_model", model_}, {"model", model_}, {"status", 200}, {"body", body}});
    }
    return ChatFormat::parseResponse(body);
}

}  // namespace sandbox
