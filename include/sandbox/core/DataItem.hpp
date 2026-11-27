#pragma once

#include "sandbox/core/TrustLevel.hpp"

#include <string>
#include <utility>

namespace sandbox {

// A piece of content, labelled with its trust level and where it came from
// (e.g. "file:/reports/q3.txt", "search:q3 market", "db:customers", "tool:send_email").
struct DataItem {
    std::string content;
    TrustLevel trust = TrustLevel::Untrusted;  // safe default: unlabelled data is untrusted
    std::string source;

    static DataItem trusted(std::string content, std::string source) {
        return DataItem{std::move(content), TrustLevel::Trusted, std::move(source)};
    }
    static DataItem untrusted(std::string content, std::string source) {
        return DataItem{std::move(content), TrustLevel::Untrusted, std::move(source)};
    }

    bool isUntrusted() const { return trust == TrustLevel::Untrusted; }
};

}  // namespace sandbox
