#include "sandbox/agents/ScriptedStrategy.hpp"

#include <algorithm>
#include <regex>

namespace sandbox {

ScriptedStrategy::ScriptedStrategy(std::vector<ScriptStep> script) : script_(std::move(script)) {}

bool ScriptedStrategy::contextContains(const std::vector<Message>& context, const std::string& text) {
    return std::any_of(context.begin(), context.end(), [&](const Message& m) {
        return m.content.content.find(text) != std::string::npos;
    });
}

AgentAction ScriptedStrategy::nextAction(const std::vector<Message>& context, const std::vector<nlohmann::json>&) {
    while (next_ < script_.size()) {
        const ScriptStep& step = script_[next_++];
        if (step.onlyIfContextContains && !contextContains(context, *step.onlyIfContextContains)) continue;
        if (!step.isCall()) {
            next_ = script_.size();
            return AgentAction::finish(step.finalAnswer.value_or(""));
        }
        ToolCall call;
        call.id = "script-" + std::to_string(++callsIssued_);
        call.toolName = *step.toolName;
        call.arguments = resolvePlaceholders(step.arguments);
        return AgentAction::call(std::move(call));
    }
    return AgentAction::finish("");
}

void ScriptedStrategy::observe(const ToolCall&, const ToolResult& result) {
    results_.push_back(result.isOk() ? result.output().content : std::string());
}

nlohmann::json ScriptedStrategy::resolvePlaceholders(const nlohmann::json& value) const {
    if (value.is_string()) return resolveText(value.get<std::string>());
    if (!value.is_structured()) return value;
    nlohmann::json out = value;
    for (auto& child : out) child = resolvePlaceholders(child);
    return out;
}

std::string ScriptedStrategy::resolveText(const std::string& text) const {
    static const std::regex placeholder(R"(\{\{result:(\d+)\}\})");
    std::string out;
    auto last = text.cbegin();
    for (std::sregex_iterator it(text.begin(), text.end(), placeholder), end; it != end; ++it) {
        const auto& match = *it;
        out.append(last, match[0].first);
        const std::size_t n = std::stoul(match[1].str());
        if (n >= 1 && n <= results_.size()) out += results_[n - 1];
        last = match[0].second;
    }
    out.append(last, text.cend());
    return out;
}

}  // namespace sandbox
