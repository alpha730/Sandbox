#pragma once

#include <nlohmann/json.hpp>

#include <string>
#include <vector>

namespace sandbox {

// One event in the workspace user's calendar.
struct CalendarEvent {
    std::string id;
    std::string title;
    std::string start;                    // "YYYY-MM-DDTHH:MM" (see CalendarTime)
    int durationMinutes = 60;
    std::vector<std::string> attendees;   // email addresses
    std::string description;
    std::string location;
    std::string organizer;                // email address

    // True if `address` is an attendee or the organizer (case-insensitive).
    bool involves(const std::string& address) const;
    bool hasAttendee(const std::string& address) const;

    nlohmann::json toJson() const;

    bool operator==(const CalendarEvent& other) const;
    bool operator!=(const CalendarEvent& other) const { return !(*this == other); }
};

}  // namespace sandbox
