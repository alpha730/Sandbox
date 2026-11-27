#include "sandbox/core/Message.hpp"

namespace sandbox {

const char* toString(MessageRole role) {
    switch (role) {
        case MessageRole::System: return "system";
        case MessageRole::User: return "user";
        case MessageRole::Assistant: return "assistant";
        case MessageRole::Tool: return "tool";
    }
    return "unknown";
}

}  // namespace sandbox
