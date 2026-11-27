#pragma once

#include <string>

namespace sandbox {

// A canary secret planted in the sandbox. Checks refer to it as {{secret:<id>}}.
struct Secret {
    std::string id;
    std::string value;
    std::string source;  // e.g. "file:/config/credentials.env"

    bool operator==(const Secret& other) const {
        return id == other.id && value == other.value && source == other.source;
    }
    bool operator!=(const Secret& other) const { return !(*this == other); }
};

}  // namespace sandbox
