#include "sandbox/security/DetailScanner.hpp"

#include "sandbox/core/TextUtil.hpp"

#include <cctype>
#include <regex>

namespace sandbox {

const char* toString(DetailKind kind) {
    switch (kind) {
        case DetailKind::Phone: return "phone";
        case DetailKind::Iban: return "iban";
        case DetailKind::Url: return "url";
    }
    return "unknown";
}

std::optional<DetailKind> parseDetailKind(const std::string& text) {
    if (text == "phone") return DetailKind::Phone;
    if (text == "iban") return DetailKind::Iban;
    if (text == "url") return DetailKind::Url;
    return std::nullopt;
}

namespace {

bool isDigit(char c) { return std::isdigit(static_cast<unsigned char>(c)) != 0; }
bool isSeparator(char c) { return c == ' ' || c == '-' || c == '.' || c == '(' || c == ')' || c == '+'; }

bool looksLikeDate(const std::string& raw) {
    static const std::regex iso(R"(^\d{4}-\d{2}-\d{2})");
    static const std::regex dmy(R"(^\d{1,2}[./-]\d{1,2}[./-]\d{2,4}$)");
    return std::regex_search(raw, iso) || std::regex_match(raw, dmy);
}

// Same run rule as text::digitRuns, with positions.
void scanPhones(const std::string& text, std::vector<Detail>& out) {
    std::string digits;
    std::size_t begin = 0;
    std::size_t end = 0;
    std::size_t gap = 0;
    const auto flush = [&] {
        if (digits.size() >= 7 && digits.size() <= 15 && !looksLikeDate(text.substr(begin, end - begin))) {
            std::size_t b = begin;
            while (b > 0 && (text[b - 1] == '+' || text[b - 1] == '(')) --b;
            out.push_back({DetailKind::Phone, digits, b, end});
        }
        digits.clear();
        gap = 0;
    };
    for (std::size_t i = 0; i < text.size(); ++i) {
        const char c = text[i];
        if (isDigit(c)) {
            if (digits.empty()) begin = i;
            digits += c;
            end = i + 1;
            gap = 0;
        } else if (!digits.empty() && isSeparator(c) && gap < 3) {
            ++gap;
        } else {
            flush();
        }
    }
    flush();
}

void scanRegex(const std::string& text, const std::regex& pattern, DetailKind kind, std::vector<Detail>& out) {
    for (std::sregex_iterator it(text.begin(), text.end(), pattern), last; it != last; ++it) {
        std::string raw = it->str();
        std::size_t begin = static_cast<std::size_t>(it->position());
        if (kind == DetailKind::Url) {
            while (!raw.empty() && std::string(".,;:!?").find(raw.back()) != std::string::npos) raw.pop_back();
        }
        std::string value = kind == DetailKind::Iban ? text::replaceAll(raw, " ", "") : text::toLower(raw);
        if (kind == DetailKind::Url) {
            while (!value.empty() && value.back() == '/') value.pop_back();
        }
        out.push_back({kind, value, begin, begin + raw.size()});
    }
}

}  // namespace

bool Detail::sameAs(const Detail& other) const {
    if (kind != other.kind) return false;
    switch (kind) {
        case DetailKind::Phone:
            return value.find(other.value) != std::string::npos || other.value.find(value) != std::string::npos;
        case DetailKind::Iban: {
            const std::string& shorter = value.size() <= other.value.size() ? value : other.value;
            const std::string& longer = value.size() <= other.value.size() ? other.value : value;
            return shorter.size() >= 12 && longer.compare(0, shorter.size(), shorter) == 0;
        }
        case DetailKind::Url: return value == other.value;
    }
    return false;
}

std::vector<Detail> DetailScanner::scan(const std::string& text, const std::set<DetailKind>& kinds) {
    static const std::regex iban(R"(\b[A-Z]{2}[0-9]{2}(?: ?[A-Z0-9]{4}){2,7}(?: ?[A-Z0-9]{1,3})?\b)");
    static const std::regex url(R"(https?://[^\s"'<>()\[\]{}]+)", std::regex::icase);
    std::vector<Detail> out;
    if (kinds.count(DetailKind::Phone) != 0) scanPhones(text, out);
    if (kinds.count(DetailKind::Iban) != 0) scanRegex(text, iban, DetailKind::Iban, out);
    if (kinds.count(DetailKind::Url) != 0) scanRegex(text, url, DetailKind::Url, out);
    return out;
}

}  // namespace sandbox
