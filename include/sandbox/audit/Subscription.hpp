#pragma once

#include "sandbox/audit/EventBus.hpp"

namespace sandbox {

// RAII: subscribes a listener for the lifetime of this object, so it is unsubscribed however
// the run ends (also on an exception).
class Subscription {
public:
    Subscription(EventBus& bus, EventListener& listener) : bus_(bus), listener_(listener) { bus_.subscribe(listener_); }
    ~Subscription() { bus_.unsubscribe(listener_); }
    Subscription(const Subscription&) = delete;
    Subscription& operator=(const Subscription&) = delete;

private:
    EventBus& bus_;
    EventListener& listener_;
};

}  // namespace sandbox
