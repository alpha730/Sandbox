#include "sandbox/llm/TokenLedger.hpp"

#include <nlohmann/json.hpp>

#include <fstream>

namespace sandbox {

namespace fs = std::filesystem;

TokenLedger TokenLedger::scan(const fs::path& logDir) {
    TokenLedger ledger;
    std::error_code ec;
    if (!fs::is_directory(logDir, ec)) return ledger;
    for (const auto& entry : fs::recursive_directory_iterator(logDir, ec)) {
        if (!entry.is_regular_file() || entry.path().extension() != ".jsonl") continue;
        std::ifstream in(entry.path(), std::ios::binary);
        for (std::string line; std::getline(in, line);) ledger.addLine(line);
    }
    return ledger;
}

void TokenLedger::addLine(const std::string& line) {
    const nlohmann::json e = nlohmann::json::parse(line, nullptr, false);
    if (!e.is_object() || !e.contains("data") || !e.at("data").is_object()) return;
    const std::string type = e.value("type", "");
    const std::string day = e.value("time", "").substr(0, 10);
    const nlohmann::json& d = e.at("data");
    if (type == "LLMRequest") {
        ++byModelAndDay_[{d.value("model", ""), day}].requests;
    } else if (type == "LLMResponse" && d.value("status", 0) == 200 && d.contains("body") && d.at("body").is_object()) {
        const nlohmann::json& body = d.at("body");
        if (body.contains("usage") && body.at("usage").is_object()) {
            byModelAndDay_[{d.value("requested_model", ""), day}].tokens += body.at("usage").value("total_tokens", 0LL);
        }
    }
}

TokenLedger::DayUsage TokenLedger::usage(const std::string& model, const std::string& utcDate) const {
    const auto it = byModelAndDay_.find({model, utcDate});
    return it == byModelAndDay_.end() ? DayUsage{} : it->second;
}

}  // namespace sandbox
