#pragma once

#include <string>

namespace sandbox {

// frontend/live.html, compiled into sandbox_serve (like the viewer template), so the server
// works from a frozen copy too.
class LivePage {
public:
    static const std::string& html();
};

}  // namespace sandbox
