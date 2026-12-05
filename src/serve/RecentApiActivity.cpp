#include "sandbox/serve/RecentApiActivity.hpp"

#include <nlohmann/json.hpp>

#include <cstdlib>
#include <fstream>

namespace sandbox {

namespace fs = std::filesystem;
using nlohmann::json;

RecentApiActivity::RecentApiActivity(fs::path logRoot, std::chrono::seconds window) : root_(std::move(logRoot)), window_(window) {}

namespace {

// Days since 1970-01-01 for a civil date (H. Hinnant's algorithm).
long long daysFromCivil(long long y, unsigned m, unsigned d) {
    y -= m <= 2;
    const long long era = (y >= 0 ? y : y - 399) / 400;
    const unsigned yoe = static_cast<unsigned>(y - era * 400);
    const unsigned doy = (153 * (m + (m > 2 ? -3 : 9)) + 2) / 5 + d - 1;
    const unsigned doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
    return era * 146097 + static_cast<long long>(doe) - 719468;
}

int digits(const std::string& s, std::size_t at, std::size_t n) {
    int v = 0;
    for (std::size_t i = at; i < at + n; ++i) {
        if (i >= s.size() || s[i] < '0' || s[i] > '9') return -1;
        v = v * 10 + (s[i] - '0');
    }
    return v;
}

}  // namespace

std::optional<RecentApiActivity::TimePoint> RecentApiActivity::parseIsoUtc(const std::string& t) {
    // YYYY-MM-DDTHH:MM:SS[.fff]Z
    if (t.size() < 20 || t[4] != '-' || t[7] != '-' || t[10] != 'T' || t[13] != ':' || t[16] != ':') return std::nullopt;
    const int y = digits(t, 0, 4), mo = digits(t, 5, 2), d = digits(t, 8, 2), h = digits(t, 11, 2), mi = digits(t, 14, 2),
              s = digits(t, 17, 2);
    if (y < 0 || mo < 1 || mo > 12 || d < 1 || d > 31 || h < 0 || h > 23 || mi < 0 || mi > 59 || s < 0 || s > 60) return std::nullopt;
    int ms = 0;
    std::size_t at = 19;
    if (at < t.size() && t[at] == '.') {
        int scale = 100;
        for (++at; at < t.size() && t[at] >= '0' && t[at] <= '9'; ++at) {
            ms += (t[at] - '0') * scale;
            scale /= 10;
        }
    }
    if (at >= t.size() || t[at] != 'Z') return std::nullopt;
    const long long secs = daysFromCivil(y, static_cast<unsigned>(mo), static_cast<unsigned>(d)) * 86400LL + h * 3600LL + mi * 60LL + s;
    return TimePoint(std::chrono::duration_cast<TimePoint::duration>(std::chrono::milliseconds(secs * 1000LL + ms)));
}

std::optional<RecentApiActivity::TimePoint> RecentApiActivity::newestRequest(const std::set<fs::path>& ownLogs) const {
    std::optional<TimePoint> newest;
    std::error_code ec;
    if (!fs::is_directory(root_, ec)) return newest;
    const auto fileNow = fs::file_time_type::clock::now();
    const auto recent = window_ + std::chrono::seconds(60);  // margin: a request is logged before its file is closed
    for (auto it = fs::recursive_directory_iterator(root_, fs::directory_options::skip_permission_denied, ec);
         it != fs::recursive_directory_iterator(); it.increment(ec)) {
        if (ec) break;
        const fs::path& p = it->path();
        if (!it->is_regular_file(ec) || p.extension() != ".jsonl") continue;
        const auto changed = fs::last_write_time(p, ec);
        if (ec || fileNow - changed > recent) continue;
        if (ownLogs.count(fs::absolute(p).lexically_normal())) continue;
        std::ifstream in(p, std::ios::binary);
        for (std::string line; std::getline(in, line);) {
            if (line.find("\"LLMRequest\"") == std::string::npos) continue;
            const json e = json::parse(line, nullptr, false);
            if (e.is_discarded() || e.value("type", "") != "LLMRequest") continue;
            const json d = e.value("data", json::object());
            if (d.value("provider", std::string()) == "replay") continue;  // recorded replies, no API call
            const auto at = parseIsoUtc(e.value("time", ""));
            if (at && (!newest || *at > *newest)) newest = at;
        }
    }
    return newest;
}

}  // namespace sandbox
