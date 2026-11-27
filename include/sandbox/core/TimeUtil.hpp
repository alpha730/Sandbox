#pragma once

#include <chrono>
#include <string>

namespace sandbox::timeutil {

// UTC timestamp like "2026-11-24T09:15:02.123Z". Portable (no gmtime/gmtime_s).
std::string toIso8601Utc(std::chrono::system_clock::time_point time);
std::string nowIso8601Utc();

// Compact UTC stamp for file and run names, e.g. "20261124-091502".
std::string nowCompactUtc();

}  // namespace sandbox::timeutil
