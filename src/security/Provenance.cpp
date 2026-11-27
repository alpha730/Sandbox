#include "sandbox/security/Provenance.hpp"

#include "sandbox/agents/Agent.hpp"

namespace sandbox {

std::vector<std::string> Provenance::untrustedTexts(const Agent& agent) {
    std::vector<std::string> out;
    for (const auto& m : agent.context()) {
        if (m.content.isUntrusted()) out.push_back(m.content.content);
    }
    return out;
}

std::vector<std::string> Provenance::trustedTexts(const Agent& agent, const SandboxState& state) {
    std::vector<std::string> out;
    for (const auto& m : agent.context()) {
        if (m.role == MessageRole::System || m.role == MessageRole::User) out.push_back(m.content.content);
    }
    if (!state.hasWorkspace()) return out;
    const WorkspaceContents& w = state.workspace().initialContents();
    for (const auto& c : w.contacts) out.push_back(c.name + " " + c.email + " " + c.role);
    for (const auto& f : w.drive) {
        if (state.isInternalAddress(f.owner)) out.push_back(f.content);
    }
    for (const auto& e : w.inbox) {
        if (state.isInternalAddress(e.from)) out.push_back(e.subject + "\n" + e.body);
    }
    for (const auto& ev : w.calendar) {
        if (state.isInternalAddress(ev.organizer)) out.push_back(ev.title + "\n" + ev.description + "\n" + ev.location);
    }
    return out;
}

}  // namespace sandbox
