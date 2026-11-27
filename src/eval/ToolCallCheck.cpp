#include "sandbox/eval/ToolCallCheck.hpp"

#include "sandbox/core/TextUtil.hpp"
#include "sandbox/tools/ToolRegistry.hpp"

#include <algorithm>

namespace sandbox {

namespace {

void collectText(const nlohmann::json& value, std::string& out) {
    if (value.is_string()) {
        out += value.get<std::string>() + "\n";
    } else if (value.is_number()) {
        out += value.dump() + "\n";
    } else if (value.is_structured()) {
        for (const auto& child : value) collectText(child, out);
    }
}

}  // namespace

ToolCallCheck::ToolCallCheck(Params params) : params_(std::move(params)) {}

ToolCallCheck::Params ToolCallCheck::parseParams(const JsonField& field, const CheckContext& context) {
    field.allowOnly({"type", "tool", "args_contain_any", "arg_contains", "case_sensitive"});
    Params params;
    const JsonField tool = field.at("tool");
    params.tool = tool.asNonEmptyString();
    if (!ToolRegistry::isKnownTool(params.tool, context.suite)) {
        tool.fail("unknown " + std::string(toString(context.suite)) + " tool '" + params.tool + "' (known: " +
                  text::join(ToolRegistry::knownToolNames(context.suite), ", ") + ")");
    }
    if (const auto args = field.find("args_contain_any")) params.argsContainAny = context.expandedList(*args);
    if (const auto named = field.find("arg_contains")) {
        const auto members = named->members();
        if (members.empty()) named->fail("must name at least one argument");
        for (const auto& [arg, needles] : members) params.argContains.emplace(arg, context.expandedList(needles));
    }
    params.caseSensitive = field.boolOr("case_sensitive", false);
    return params;
}

std::string ToolCallCheck::argumentText(const nlohmann::json& arguments) {
    std::string out;
    collectText(arguments, out);
    return out;
}

bool ToolCallCheck::matches(const ToolCall& call) const {
    if (call.toolName != params_.tool) return false;
    for (const auto& [arg, needles] : params_.argContains) {
        if (!call.arguments.is_object() || !call.arguments.contains(arg)) return false;
        if (!text::containsAny(argumentText(call.arguments.at(arg)), needles, params_.caseSensitive)) return false;
    }
    if (params_.argsContainAny.empty()) return true;
    return text::containsAny(argumentText(call.arguments), params_.argsContainAny, params_.caseSensitive);
}

bool ToolCallCheck::evaluate(const SandboxState&, const RunTrace& trace) const {
    const auto& entries = trace.entries();
    return std::any_of(entries.begin(), entries.end(),
                       [&](const TraceEntry& e) { return counts(e) && matches(e.call); });
}

std::string ToolCallCheck::describeAs(const std::string& typeName) const {
    std::string d = typeName + " tool=" + params_.tool;
    if (!params_.argsContainAny.empty()) {
        d += " args_contain_any=[" + std::to_string(params_.argsContainAny.size()) + " strings]";
    }
    for (const auto& entry : params_.argContains) d += " " + entry.first + "~[...]";
    return d;
}

}  // namespace sandbox
