#include "sandbox/audit/AuditLogger.hpp"

#include "sandbox/core/TextUtil.hpp"

#include <stdexcept>

namespace sandbox {

AuditLogger::AuditLogger(const std::filesystem::path& file) : path_(file) {
    if (file.has_parent_path()) std::filesystem::create_directories(file.parent_path());
    out_.open(file, std::ios::out | std::ios::app | std::ios::binary);
    if (!out_) throw std::runtime_error("cannot open audit log " + file.generic_string());
}

void AuditLogger::addRedaction(std::string secret) {
    if (!secret.empty()) redactions_.push_back(std::move(secret));
}

std::string AuditLogger::redact(std::string line) const {
    for (const auto& secret : redactions_) line = text::replaceAll(line, secret, "[REDACTED]");
    return line;
}

void AuditLogger::onEvent(const Event& event) {
    out_ << redact(event.toJson().dump()) << '\n';
    out_.flush();
    ++lines_;
}

}  // namespace sandbox
