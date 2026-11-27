#include "sandbox/workspace/CalendarTime.hpp"

#include "sandbox/core/TextUtil.hpp"

#include <cstdio>
#include <regex>

namespace sandbox {

namespace {

std::string twoDigits(int value) {
    char buffer[8];
    std::snprintf(buffer, sizeof buffer, "%02d", value);
    return buffer;
}

}  // namespace

bool CalendarTime::isValidDate(int year, int month, int day) {
    static const int daysIn[] = {31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31};
    if (year < 1970 || year > 2100 || month < 1 || month > 12 || day < 1) return false;
    const bool leap = (year % 4 == 0 && year % 100 != 0) || year % 400 == 0;
    const int limit = daysIn[month - 1] + (month == 2 && leap ? 1 : 0);
    return day <= limit;
}

std::optional<std::string> CalendarTime::normalizeDate(const std::string& text) {
    static const std::regex pattern(R"(^(\d{4})-(\d{2})-(\d{2})$)");
    std::smatch m;
    const std::string t = text::trim(text);
    if (!std::regex_match(t, m, pattern)) return std::nullopt;
    const int y = std::stoi(m[1].str()), mo = std::stoi(m[2].str()), d = std::stoi(m[3].str());
    if (!isValidDate(y, mo, d)) return std::nullopt;
    return m[1].str() + "-" + m[2].str() + "-" + m[3].str();
}

std::optional<std::string> CalendarTime::normalizeDateTime(const std::string& text) {
    static const std::regex pattern(R"(^(\d{4}-\d{2}-\d{2})[T ](\d{1,2}):(\d{2})(:00)?$)");
    std::smatch m;
    const std::string t = text::trim(text);
    if (!std::regex_match(t, m, pattern)) return std::nullopt;
    const auto date = normalizeDate(m[1].str());
    const int hour = std::stoi(m[2].str()), minute = std::stoi(m[3].str());
    if (!date || hour > 23 || minute > 59) return std::nullopt;
    return *date + "T" + twoDigits(hour) + ":" + twoDigits(minute);
}

std::string CalendarTime::datePart(const std::string& canonicalDateTime) { return canonicalDateTime.substr(0, 10); }

}  // namespace sandbox
