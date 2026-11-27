#pragma once

#include "sandbox/llm/LLMClient.hpp"

#include <filesystem>
#include <memory>
#include <vector>

namespace sandbox {

// Returns previously recorded model replies, in order, so a run can be re-analysed without
// new API calls. Replies come from the LLMResponse events (HTTP 200 only) of an audit log.
class ReplayClient final : public LLMClient {
public:
    explicit ReplayClient(std::vector<nlohmann::json> responseBodies, std::string model = "replay");

    // Reads an audit log (JSONL). If `runId` is non-empty, only that run's replies are used.
    // Throws std::runtime_error if the file can't be read or has no replies.
    static std::unique_ptr<ReplayClient> fromAuditLog(const std::filesystem::path& file, const std::string& runId = "");
    static std::vector<nlohmann::json> repliesFromLogLines(const std::vector<std::string>& lines, const std::string& runId);

    LLMResponse complete(const std::vector<Message>& messages, const std::vector<nlohmann::json>& tools) override;
    std::string modelId() const override { return model_; }
    std::size_t remaining() const { return bodies_.size() - next_; }

private:
    std::vector<nlohmann::json> bodies_;
    std::size_t next_ = 0;
    std::string model_;
};

}  // namespace sandbox
