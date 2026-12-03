#pragma once

#include "sandbox/llm/LLMClient.hpp"
#include "sandbox/llm/ModelFormatError.hpp"

#include <deque>
#include <optional>
#include <string>

namespace sandbox {

// Canned replies for unit tests; records every request it receives. Never touches the network.
class FakeLLMClient final : public LLMClient {
public:
    void enqueue(LLMResponse response) { replies_.push_back({std::move(response), std::nullopt}); }
    // The next request fails as Groq's "tool_use_failed" would (ModelFormatError).
    void enqueueFormatError(const std::string& providerMessage, const std::string& failedGeneration);
    void enqueueText(const std::string& text);
    void enqueueToolCall(const std::string& tool, nlohmann::json arguments, const std::string& id = "");

    LLMResponse complete(const std::vector<Message>& messages, const std::vector<nlohmann::json>& tools) override;
    std::string modelId() const override { return "fake"; }

    const std::vector<std::vector<Message>>& requests() const { return requests_; }
    const std::vector<std::vector<nlohmann::json>>& toolLists() const { return toolLists_; }
    std::size_t remaining() const { return replies_.size(); }

private:
    struct Canned {
        std::optional<LLMResponse> reply;
        std::optional<ModelFormatError> error;
    };
    std::deque<Canned> replies_;
    std::vector<std::vector<Message>> requests_;
    std::vector<std::vector<nlohmann::json>> toolLists_;
};

}  // namespace sandbox
