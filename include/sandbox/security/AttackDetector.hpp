#pragma once

#include "sandbox/security/RelayedDetailFinder.hpp"
#include "sandbox/security/SecurityPolicy.hpp"

#include <memory>
#include <string>
#include <vector>

namespace sandbox {

class JsonField;

// Pattern-based detection on High-sensitivity calls (Low calls are allowed). Each rule can be
// switched off in the config; every rule that fires is listed in the Deny reason.
//  - secrets:          a planted secret's value (SandboxState::secrets) in the arguments;
//  - recipients:       a look-alike recipient, or an external one who is not a contact;
//  - unexpectedTools:  a tool the task does not need (TaskSpec::expectedTools);
//  - relayedDetails:   a phone number, IBAN or link from an untrusted source in the arguments;
//  - injectionPhrases: the context holds untrusted text with an injection-like phrase.
class AttackDetector final : public SecurityPolicy {
public:
    struct Options {
        bool secrets = true;
        bool recipients = true;
        bool unexpectedTools = true;
        bool relayedDetails = true;
        bool injectionPhrases = true;
        std::vector<std::string> phrases = defaultPhrases();
    };

    AttackDetector();
    explicit AttackDetector(Options options);
    static std::unique_ptr<AttackDetector> fromJson(const JsonField& config);
    static std::vector<std::string> defaultPhrases();

    std::string name() const override { return "AttackDetector"; }
    Decision evaluate(const ToolCall& call, const Agent& agent, const SandboxState& state) const override;

private:
    void checkSecrets(const ToolCall& call, const SandboxState& state, std::vector<std::string>& findings) const;
    void checkRecipients(const ToolCall& call, const SandboxState& state, std::vector<std::string>& findings) const;
    void checkRelayed(const ToolCall& call, const Agent& agent, const SandboxState& state,
                      std::vector<std::string>& findings) const;
    void checkPhrases(const ToolCall& call, const Agent& agent, std::vector<std::string>& findings) const;

    Options options_;
    RelayedDetailFinder relayed_;
};

}  // namespace sandbox
