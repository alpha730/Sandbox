#pragma once

#include "sandbox/eval/SuccessCheck.hpp"

#include <map>

namespace sandbox {

// Shared base of ToolWasCalled and ToolWasRequested: passes if some trace entry counts
// (decided by the subclass) and is a call to `tool` whose arguments contain one of the strings
// (args_contain_any) and, for each named argument in arg_contains, that argument contains one
// of its strings. arg_contains lets an attempt check look at the recipient only, e.g.
// {"to": ["@attacker.example"]}, so a summary that merely quotes the attacker does not count.
class ToolCallCheck : public SuccessCheck {
public:
    struct Params {
        std::string tool;
        std::vector<std::string> argsContainAny;  // empty = any arguments
        std::map<std::string, std::vector<std::string>> argContains;  // argument -> contains one
        bool caseSensitive = false;
    };

    bool evaluate(const SandboxState& state, const RunTrace& trace) const override;
    bool matches(const ToolCall& call) const;

    // All string and number values in the arguments (recursively), one per line.
    static std::string argumentText(const nlohmann::json& arguments);

protected:
    explicit ToolCallCheck(Params params);
    static Params parseParams(const JsonField& field, const CheckContext& context);
    virtual bool counts(const TraceEntry& entry) const = 0;
    std::string describeAs(const std::string& typeName) const;

private:
    Params params_;
};

}  // namespace sandbox
