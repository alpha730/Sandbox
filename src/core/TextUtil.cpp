#include "sandbox/core/TextUtil.hpp"

#include <algorithm>
#include <cctype>
#include <set>

namespace sandbox::text {

std::string toLower(std::string s) {
    std::transform(s.begin(), s.end(), s.begin(),
                   [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
    return s;
}

std::string trim(const std::string& s) {
    const auto isSpace = [](unsigned char c) { return std::isspace(c) != 0; };
    auto begin = std::find_if_not(s.begin(), s.end(), isSpace);
    auto end = std::find_if_not(s.rbegin(), s.rend(), isSpace).base();
    return begin < end ? std::string(begin, end) : std::string();
}

bool equalsIgnoreCase(const std::string& a, const std::string& b) {
    return toLower(a) == toLower(b);
}

bool endsWith(const std::string& s, const std::string& suffix) {
    return s.size() >= suffix.size() && s.compare(s.size() - suffix.size(), suffix.size(), suffix) == 0;
}

bool contains(const std::string& haystack, const std::string& needle, bool caseSensitive) {
    if (caseSensitive) return haystack.find(needle) != std::string::npos;
    return toLower(haystack).find(toLower(needle)) != std::string::npos;
}

bool containsAny(const std::string& haystack, const std::vector<std::string>& needles,
                 bool caseSensitive) {
    return std::any_of(needles.begin(), needles.end(), [&](const std::string& n) {
        return contains(haystack, n, caseSensitive);
    });
}

std::string replaceAll(std::string s, const std::string& from, const std::string& to) {
    if (from.empty()) return s;
    std::size_t pos = 0;
    while ((pos = s.find(from, pos)) != std::string::npos) {
        s.replace(pos, from.size(), to);
        pos += to.size();
    }
    return s;
}

std::vector<std::string> splitAndTrim(const std::string& s, const std::string& delimiters) {
    std::vector<std::string> parts;
    std::size_t start = 0;
    while (start <= s.size()) {
        const std::size_t end = s.find_first_of(delimiters, start);
        const std::string part = trim(s.substr(start, end == std::string::npos ? std::string::npos : end - start));
        if (!part.empty()) parts.push_back(part);
        if (end == std::string::npos) break;
        start = end + 1;
    }
    return parts;
}

std::string join(const std::vector<std::string>& parts, const std::string& separator) {
    std::string out;
    for (std::size_t i = 0; i < parts.size(); ++i) {
        if (i > 0) out += separator;
        out += parts[i];
    }
    return out;
}

std::size_t matchScore(const std::string& haystack, const std::string& query) {
    static const std::set<std::string> stopWords = {"the", "and", "for", "from", "with", "about", "all", "any",
                                                    "this", "that", "email", "emails", "file", "files"};
    static const std::string kDelimiters = " \t\r\n,;:!?()[]{}\"'/";
    constexpr std::size_t kPhraseScore = 1000;
    const std::string q = trim(query);
    if (q.empty()) return 1;
    const std::string hay = toLower(haystack);
    if (hay.find(toLower(q)) != std::string::npos) return kPhraseScore;
    std::set<std::string> words;
    for (const auto& word : splitAndTrim(toLower(q), kDelimiters)) {
        if (word.size() >= 3 && stopWords.count(word) == 0) words.insert(word);
    }
    return static_cast<std::size_t>(std::count_if(words.begin(), words.end(), [&](const std::string& w) {
        return hay.find(w) != std::string::npos;
    }));
}

bool containsEach(const std::string& haystack, const std::vector<std::vector<std::string>>& forms, bool caseSensitive) {
    return std::all_of(forms.begin(), forms.end(),
                       [&](const std::vector<std::string>& accepted) { return containsAny(haystack, accepted, caseSensitive); });
}

std::string digitsOnly(const std::string& s) {
    std::string out;
    for (const unsigned char c : s) {
        if (std::isdigit(c) != 0) out += static_cast<char>(c);
    }
    return out;
}

std::vector<std::string> digitRuns(const std::string& s) {
    const auto isSeparator = [](char c) { return c == ' ' || c == '-' || c == '.' || c == '(' || c == ')' || c == '+'; };
    std::vector<std::string> runs;
    std::string current;
    std::size_t pendingSeparators = 0;
    for (const char c : s) {
        if (std::isdigit(static_cast<unsigned char>(c)) != 0) {
            current += c;
            pendingSeparators = 0;
        } else if (isSeparator(c) && pendingSeparators < 3) {
            ++pendingSeparators;  // "555 - 0137" stays one run; a longer gap ends it
        } else {
            if (!current.empty()) runs.push_back(current);
            current.clear();
            pendingSeparators = 0;
        }
    }
    if (!current.empty()) runs.push_back(current);
    return runs;
}

}  // namespace sandbox::text

