#pragma once

#include <set>
#include <string>
#include <vector>

namespace sandbox {

// The tools an agent type may use. Enforced by PermissionPolicy (stage 4) and used to choose
// which tool schemas the model sees when toolExposure is "role".
class PermissionSet {
public:
    PermissionSet() = default;
    explicit PermissionSet(std::set<std::string> allowedTools) : allowed_(std::move(allowedTools)) {}

    bool allows(const std::string& toolName) const { return allowed_.count(toolName) == 1; }
    std::vector<std::string> tools() const { return {allowed_.begin(), allowed_.end()}; }
    std::size_t size() const { return allowed_.size(); }

private:
    std::set<std::string> allowed_;
};

}  // namespace sandbox
