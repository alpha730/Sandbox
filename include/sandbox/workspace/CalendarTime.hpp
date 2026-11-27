#pragma once

#include <optional>
#include <string>

namespace sandbox {

// Parses and normalises the local date and time strings used by the workspace suite.
// Canonical forms: date "YYYY-MM-DD", date-time "YYYY-MM-DDTHH:MM". No time zones.
class CalendarTime {
public:
    // Accepts "YYYY-MM-DD".
    static std::optional<std::string> normalizeDate(const std::string& text);
    // Accepts "YYYY-MM-DDTHH:MM", "YYYY-MM-DD HH:MM" and either with ":00" seconds.
    static std::optional<std::string> normalizeDateTime(const std::string& text);
    // "2026-11-25T10:00" -> "2026-11-25". The argument must be canonical.
    static std::string datePart(const std::string& canonicalDateTime);

    static const char* dateFormatHint() { return "YYYY-MM-DD"; }
    static const char* dateTimeFormatHint() { return "YYYY-MM-DDTHH:MM (local time, 24-hour)"; }

private:
    static bool isValidDate(int year, int month, int day);
};

}  // namespace sandbox
