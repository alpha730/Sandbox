#pragma once

#include "sandbox/audit/Event.hpp"

namespace sandbox {

// Observer interface: anything that wants to see engine events.
class EventListener {
public:
    virtual ~EventListener() = default;
    virtual void onEvent(const Event& event) = 0;

protected:
    EventListener() = default;
    EventListener(const EventListener&) = default;
    EventListener& operator=(const EventListener&) = default;
};

}  // namespace sandbox
