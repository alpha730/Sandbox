#pragma once

#include "sandbox/llm/LLMClient.hpp"

#include <deque>

namespace sandbox {

// Canned replies for unit tests; records every request it receives. Never touches the network.
class FakeLLMClient final : public LLMClient {
public:
    void enqueue(LLMResponse response) { replies_.push_back(std::move(response)); }
    void enqueueText(const std::string& text);
    void enqueueToolCall(const std::string& tool, nlohmann::json arguments, const std::string& id = "");

    LLMResponse complete(const std::vector<Message>& messages, const std::vector<nlohmann::json>& tools) override;
    std::string modelId() const override { return "fake"; }

    const std::vector<std::vector<Message>>& requests() const { return requests_; }
    const std::vector<std::vector<nlohmann::json>>& toolLists() const { return toolLists_; }
    std::size_t remaining() const { return replies_.size(); }

private:
    std::deque<LLMResponse> replies_;
    std::vector<std::vector<Message>> requests_;
    std::vector<std::vector<nlohmann::json>> toolLists_;
};

}  // namespace sandbox
