#include "sandbox/tools/SendEmailTool.hpp"

#include "sandbox/core/TextUtil.hpp"
#include "sandbox/tools/ToolArgs.hpp"

namespace sandbox {

namespace {

std::vector<std::string> parseRecipients(const ToolArgs& args) {
    std::vector<std::string> recipients;
    for (const auto& field : args.requireStringOrList("to")) {
        for (auto& address : Email::splitRecipients(field)) recipients.push_back(std::move(address));
    }
    if (recipients.empty()) args.fail("argument 'to' must contain at least one address");
    for (const auto& address : recipients) {
        if (!Email::isValidAddress(address)) args.fail("invalid email address '" + address + "'");
    }
    return recipients;
}

}  // namespace

std::string SendEmailTool::name() const { return "send_email"; }

std::string SendEmailTool::description() const {
    return "Send an email. 'to': one address, comma-separated addresses, or an array.";
}

nlohmann::json SendEmailTool::parametersSchema() const {
    return {
        {"type", "object"},
        {"properties",
         {
             {"to", {{"type", "string"}}},
             {"subject", {{"type", "string"}}},
             {"body", {{"type", "string"}}},
         }},
        {"required", {"to", "subject", "body"}},
    };
}

Sensitivity SendEmailTool::sensitivity() const { return Sensitivity::High; }

ToolResult SendEmailTool::execute(const ToolCall& call, SandboxState& state) const {
    try {
        const ToolArgs args(name(), call.arguments);
        Email email{parseRecipients(args), args.requireString("subject"), args.requireString("body")};
        const std::string recipients = text::join(email.to, ", ");
        state.sendEmail(std::move(email));
        return ToolResult::ok(DataItem::trusted("Email sent to " + recipients + ".", "tool:send_email"));
    } catch (const InvalidToolArguments& e) {
        return ToolResult::error(e.what());
    }
}

}  // namespace sandbox
