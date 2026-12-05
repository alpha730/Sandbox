#include "sandbox/serve/LivePage.hpp"

#include <cstddef>

// Generated at configure time from frontend/live.html (cmake/EmbeddedFile.cpp.in).
extern const unsigned char kSandboxLivePage[];
extern const std::size_t kSandboxLivePageSize;

namespace sandbox {

const std::string& LivePage::html() {
    static const std::string text(reinterpret_cast<const char*>(kSandboxLivePage), kSandboxLivePageSize);
    return text;
}

}  // namespace sandbox
