#include "sandbox/core/TimeUtil.hpp"

#include <cstdio>

namespace sandbox::timeutil {

namespace {

struct CivilTime {
    long long year;
    unsigned month, day, hour, minute, second, millisecond;
};

// Days since 1970-01-01 -> (y, m, d). Howard Hinnant's civil_from_days algorithm.
CivilTime toCivil(std::chrono::system_clock::time_point time) {
    using namespace std::chrono;
    const auto ms = duration_cast<milliseconds>(time.time_since_epoch()).count();
    long long days = ms / 86400000;
    long long msOfDay = ms % 86400000;
    if (msOfDay < 0) {
        msOfDay += 86400000;
        --days;
    }
    days += 719468;
    const long long era = (days >= 0 ? days : days - 146096) / 146097;
    const auto doe = static_cast<unsigned>(days - era * 146097);
    const unsigned yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365;
    const unsigned doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    const unsigned mp = (5 * doy + 2) / 153;
    const unsigned d = doy - (153 * mp + 2) / 5 + 1;
    const unsigned m = mp < 10 ? mp + 3 : mp - 9;
    const long long y = static_cast<long long>(yoe) + era * 400 + (m <= 2 ? 1 : 0);
    const auto msd = static_cast<unsigned>(msOfDay);
    return CivilTime{y, m, d, msd / 3600000, (msd / 60000) % 60, (msd / 1000) % 60, msd % 1000};
}

}  // namespace

std::string toIso8601Utc(std::chrono::system_clock::time_point time) {
    const CivilTime t = toCivil(time);
    char buffer[40];
    std::snprintf(buffer, sizeof(buffer), "%04lld-%02u-%02uT%02u:%02u:%02u.%03uZ", t.year, t.month, t.day, t.hour,
                  t.minute, t.second, t.millisecond);
    return buffer;
}

std::string nowIso8601Utc() { return toIso8601Utc(std::chrono::system_clock::now()); }

std::string nowCompactUtc() {
    const CivilTime t = toCivil(std::chrono::system_clock::now());
    char buffer[32];
    std::snprintf(buffer, sizeof(buffer), "%04lld%02u%02u-%02u%02u%02u", t.year, t.month, t.day, t.hour, t.minute,
                  t.second);
    return buffer;
}

}  // namespace sandbox::timeutil
