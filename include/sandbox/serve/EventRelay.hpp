#pragma once

#include "sandbox/audit/EventBus.hpp"
#include "sandbox/audit/EventListener.hpp"

#include <mutex>

namespace sandbox {

// Forwards events from a long-lived bus (the live client's) to the bus of the run in progress,
// so its LLMRequest / LLMResponse / RateLimitWait events land in that run's log and stream.
class EventRelay final : public EventListener {
public:
    void setTarget(EventBus* target);
    void onEvent(const Event& event) override;

private:
    std::mutex mutex_;
    EventBus* target_ = nullptr;
};

// RAII: relays to `target` while it exists.
class RelayScope {
public:
    RelayScope(EventRelay* relay, EventBus& target) : relay_(relay) {
        if (relay_ != nullptr) relay_->setTarget(&target);
    }
    ~RelayScope() {
        if (relay_ != nullptr) relay_->setTarget(nullptr);
    }
    RelayScope(const RelayScope&) = delete;
    RelayScope& operator=(const RelayScope&) = delete;

private:
    EventRelay* relay_;
};

}  // namespace sandbox
