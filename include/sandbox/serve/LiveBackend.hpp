#pragma once

#include "sandbox/audit/EventBus.hpp"
#include "sandbox/llm/LLMClient.hpp"
#include "sandbox/llm/LLMConfig.hpp"

#include <functional>
#include <string>

namespace sandbox {

// The live model, as the CLI hands it to the control panel: a client (GroqClient wrapped in
// FormatRetryClient, which keeps its pacing state across runs), the bus it publishes to, and
// the model check. The API key stays inside GroqClient: nothing here holds it, so no response
// of the server can contain it. `client == nullptr` means live mode is off, for `unavailable`.
struct LiveBackend {
    LLMClient* client = nullptr;
    EventBus* events = nullptr;          // relayed to the running run's bus
    std::function<void()> checkModel;    // GroqClient::requireModelAvailable
    LLMConfig config;
    std::string unavailable = "live mode is off";

    bool available() const { return client != nullptr; }
};

}  // namespace sandbox
