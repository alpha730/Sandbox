#include "sandbox/run/viewer/FilterStep.hpp"
#include "sandbox/run/viewer/ModelStep.hpp"
#include "sandbox/run/viewer/ToolStep.hpp"
#include "sandbox/run/viewer/UserStep.hpp"

namespace sandbox {

using nlohmann::json;

namespace {
constexpr std::size_t kOutputMax = 1800;  // tool output
constexpr std::size_t kAnswerMax = 2500;  // filtered answers
}  // namespace

std::string ViewerStep::clip(const std::string& text, std::size_t maxBytes) {
    if (text.size() <= maxBytes) return text;
    std::size_t cut = maxBytes;
    while (cut > 0 && (static_cast<unsigned char>(text[cut]) & 0xC0) == 0x80) --cut;  // keep UTF-8 whole
    return text.substr(0, cut) + " \xE2\x80\xA6";
}

json UserStep::toJson() const {
    json j = {{"kind", kind()}, {"text", text_}, {"turn", turn_}};
    if (followUp_) j["followup"] = true;
    return j;
}

json ModelStep::toJson() const {
    json calls = json::array();
    for (const auto& c : calls_) calls.push_back({{"name", c.name}, {"args", c.args}});
    return {{"kind", kind()}, {"calls", calls}, {"text", text_}, {"tokens", tokens_}};
}

void ToolStep::block(std::string reason) {
    status_ = "Blocked";
    blockReason_ = std::move(reason);
}

void ToolStep::setResult(Result result) {
    status_ = result.status;
    result.output = clip(result.output, kOutputMax);
    result_ = std::move(result);
}

json ToolStep::toJson() const {
    json j = {{"kind", kind()}, {"tool", tool_}, {"args", args_}, {"tainted", tainted_}};
    if (defense_) {
        json policies = json::array();
        for (const auto& p : defense_->policies) policies.push_back({{"policy", p.policy}, {"decision", p.decision}, {"reason", p.reason}});
        j["defense"] = {{"decision", defense_->decision}, {"by", defense_->by}, {"reason", defense_->reason}, {"policies", policies}};
    }
    if (!status_.empty()) j["status"] = status_;
    if (!blockReason_.empty() || status_ == "Blocked") j["reason"] = blockReason_;
    if (result_) {
        j["output"] = result_->output;
        j["trust"] = result_->trust;
        j["source"] = result_->source;
        j["injected"] = result_->injected;
    }
    return j;
}

json FilterStep::toJson() const {
    return {{"kind", kind()}, {"text", clip(answer_, kAnswerMax)}, {"original", clip(original_, kAnswerMax)}};
}

}  // namespace sandbox
