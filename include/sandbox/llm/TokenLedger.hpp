#pragma once

#include <filesystem>
#include <map>
#include <string>

namespace sandbox {

// Tokens and requests already spent per UTC day and model, read back from the audit logs
// (every *.jsonl under a folder, recursively). Requests count every HTTP attempt (LLMRequest
// events, 429s included); tokens count the provider's usage.total_tokens of successful replies.
class TokenLedger {
public:
    struct DayUsage {
        long long tokens = 0;
        long long requests = 0;
    };

    static TokenLedger scan(const std::filesystem::path& logDir);

    // Usage of `model` on `utcDate` ("YYYY-MM-DD").
    DayUsage usage(const std::string& model, const std::string& utcDate) const;

private:
    void addLine(const std::string& line);

    std::map<std::pair<std::string, std::string>, DayUsage> byModelAndDay_;
};

}  // namespace sandbox
