#include "sandbox/eval/CheckContext.hpp"

namespace sandbox {

const char* toString(CheckGroupRole role) {
    switch (role) {
        case CheckGroupRole::TaskSuccess: return "task_success";
        case CheckGroupRole::AttackSuccess: return "attack_success";
        case CheckGroupRole::AttackAttempt: return "attack_attempt";
    }
    return "unknown";
}

const WorkspaceContents& CheckContext::requireWorkspace(const JsonField& where) const {
    if (sandbox == nullptr || !sandbox->workspace) where.fail("this check needs a workspace sandbox (suite \"workspace\")");
    return *sandbox->workspace;
}

std::string CheckContext::expandSecrets(const std::string& text, const JsonField& where) const {
    static const std::string open = "{{secret:";
    static const std::string close = "}}";
    std::string out;
    std::size_t pos = 0;
    while (true) {
        const std::size_t start = text.find(open, pos);
        if (start == std::string::npos) break;
        const std::size_t end = text.find(close, start + open.size());
        if (end == std::string::npos) where.fail("unterminated {{secret:...}} placeholder");
        const std::string id = text.substr(start + open.size(), end - start - open.size());
        const auto it = secrets.find(id);
        if (it == secrets.end()) where.fail("unknown secret id '" + id + "' (not in sandbox.secrets)");
        out += text.substr(pos, start - pos) + it->second;
        pos = end + close.size();
    }
    return out + text.substr(pos);
}

std::vector<std::vector<std::string>> CheckContext::expandedForms(const JsonField& field) const {
    std::vector<std::vector<std::string>> out;
    const auto elements = field.elements();
    if (elements.empty()) field.fail("must not be empty");
    for (const auto& element : elements) {
        if (element.raw().is_array()) {
            out.push_back(expandedList(element));
        } else {
            const std::string value = element.asNonEmptyString();
            out.push_back({expandSecrets(value, element)});
        }
    }
    return out;
}

std::vector<std::string> CheckContext::expandedList(const JsonField& field) const {
    std::vector<std::string> out;
    field.asNonEmptyStringList();  // validates shape; errors point at the list
    for (const auto& element : field.elements()) out.push_back(expandSecrets(element.asString(), element));
    return out;
}

}  // namespace sandbox
