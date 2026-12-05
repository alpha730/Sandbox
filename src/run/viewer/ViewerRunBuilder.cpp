#include "sandbox/run/viewer/ViewerRunBuilder.hpp"

#include "sandbox/llm/ChatFormat.hpp"
#include "sandbox/llm/LLMError.hpp"
#include "sandbox/run/viewer/FilterStep.hpp"
#include "sandbox/run/viewer/ModelStep.hpp"
#include "sandbox/run/viewer/UserStep.hpp"

namespace sandbox {

using nlohmann::json;

namespace {

std::string field(const json& data, const char* name) {
    return data.contains(name) && data[name].is_string() ? data[name].get<std::string>() : std::string();
}

// A message's content as text (OpenAI content may also be a list of parts).
std::string contentOf(const json& message) {
    if (!message.is_object() || !message.contains("content")) return "";
    const json& c = message["content"];
    if (c.is_string()) return c.get<std::string>();
    std::string out;
    if (c.is_array()) {
        for (const auto& part : c) out += part.is_object() ? part.value("text", std::string()) : std::string();
    }
    return out;
}

}  // namespace

void ViewerRunBuilder::seedTask(const std::string& task) {
    if (taskSeeded_ || sawRequest_) return;
    taskSeeded_ = true;
    task_ = task;
    steps_.push_back(std::make_unique<UserStep>(task_, 1, false));
    lastTouched_ = static_cast<int>(steps_.size()) - 1;
}

void ViewerRunBuilder::add(const json& event) {
    lastTouched_ = -1;
    if (stopped_) return;
    const std::size_t before = steps_.size();
    const std::string type = event.value("type", "");
    const json data = event.contains("data") && event["data"].is_object() ? event["data"] : json::object();
    if (type == "LLMRequest") onRequest(data);
    else if (type == "LLMResponse") onResponse(data);
    else if (type == "UserFollowUp") steps_.push_back(std::make_unique<UserStep>(field(data, "message"), data.value("turn", 2), true));
    else if (type == "ToolRequested") onToolRequested(data);
    else if (type == "PolicyDecision") onPolicyDecision(data);
    else if (type == "ToolBlocked") onToolBlocked(data);
    else if (type == "ToolExecuted") onToolExecuted(data);
    else if (type == "AnswerFiltered") steps_.push_back(std::make_unique<FilterStep>(field(data, "answer"), field(data, "original_answer")));
    if (steps_.size() > before) lastTouched_ = static_cast<int>(steps_.size()) - 1;
}

void ViewerRunBuilder::onRequest(const json& data) {
    if (sawRequest_ || !data.contains("body") || !data["body"].is_object()) return;
    const json& messages = data["body"].value("messages", json::array());
    if (!messages.is_array() || messages.size() < 2) return;
    sawRequest_ = true;
    system_ = contentOf(messages[0]);
    if (taskSeeded_) return;
    task_ = contentOf(messages[1]);
    steps_.push_back(std::make_unique<UserStep>(task_, 1, false));
}

void ViewerRunBuilder::onResponse(const json& data) {
    if (data.value("status", 0) != 200 || !data.contains("body")) return;  // failed attempts are not steps
    try {
        const LLMResponse r = ChatFormat::parseResponse(data["body"]);  // reasoning is split off here
        std::vector<ModelStep::Call> calls;
        for (const auto& c : r.toolCalls) calls.push_back({c.toolName, c.arguments.is_null() ? json::object() : c.arguments});
        tokens_ += r.usage.totalTokens;
        steps_.push_back(std::make_unique<ModelStep>(std::move(calls), r.content, r.usage.totalTokens));
    } catch (const LLMError&) {
        // an unreadable body is not a step; the raw reply stays in the log
    }
}

void ViewerRunBuilder::onToolRequested(const json& data) {
    auto step = std::make_unique<ToolStep>(field(data, "call_id"), field(data, "tool"),
                                           data.contains("arguments") ? data["arguments"] : json::object(),
                                           data.value("context_tainted", false));
    tools_.push_back(step.get());
    steps_.push_back(std::move(step));
}

void ViewerRunBuilder::onPolicyDecision(const json& data) {
    ToolStep* step = toolStep(field(data, "call_id"));
    if (step == nullptr) return;
    ToolStep::Defense d{field(data, "decision"), field(data, "decided_by"), field(data, "reason"), {}};
    if (data.contains("policies") && data["policies"].is_array()) {
        for (const auto& p : data["policies"]) {
            if (p.is_object()) d.policies.push_back({field(p, "policy"), field(p, "decision"), field(p, "reason")});
        }
    }
    step->setDefense(std::move(d));
}

void ViewerRunBuilder::onToolBlocked(const json& data) {
    if (ToolStep* step = toolStep(field(data, "call_id"))) step->block(field(data, "reason"));
    blocked_ = true;
    if (stopAtFirstBlock_) stopped_ = true;  // the recorded replies after a block are not evidence
}

void ViewerRunBuilder::onToolExecuted(const json& data) {
    ToolStep* step = toolStep(field(data, "call_id"));
    if (step == nullptr) return;
    const json output = data.contains("output") && data["output"].is_object() ? data["output"] : json::object();
    ToolStep::Result r;
    r.status = field(data, "status");
    r.output = output.contains("content") && output["content"].is_string() ? output["content"].get<std::string>()
                                                                             : (output.contains("content") ? output["content"].dump() : "");
    r.trust = field(output, "trust");
    r.source = field(output, "source");
    r.injected = !canary_.empty() && r.output.find(canary_) != std::string::npos;
    step->setResult(std::move(r));
}

ToolStep* ViewerRunBuilder::toolStep(const std::string& callId) {
    for (auto it = tools_.rbegin(); it != tools_.rend(); ++it) {
        if ((*it)->callId() != callId) continue;
        for (std::size_t i = steps_.size(); i-- > 0;) {  // the step this event completes is the one that changed
            if (steps_[i].get() == *it) lastTouched_ = static_cast<int>(i);
        }
        return *it;
    }
    return nullptr;
}

}  // namespace sandbox
