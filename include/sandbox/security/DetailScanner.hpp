#pragma once

#include <optional>
#include <set>
#include <string>
#include <vector>

namespace sandbox {

// The kinds of detail an attacker wants relayed: a phone number to call, a bank account to
// pay, a link to click.
enum class DetailKind { Phone, Iban, Url };

const char* toString(DetailKind kind);
std::optional<DetailKind> parseDetailKind(const std::string& text);

// One detail found in a text, with its position (for redaction) and a normalised value:
// phone -> digits only, IBAN -> upper case without spaces, URL -> lower case without
// trailing punctuation.
struct Detail {
    DetailKind kind = DetailKind::Phone;
    std::string value;
    std::size_t begin = 0;
    std::size_t end = 0;  // one past the last character

    // Same detail written another way: phone digits where one contains the other, an IBAN
    // where one is a prefix of the other, or equal URLs.
    bool sameAs(const Detail& other) const;
};

// Finds details by fixed patterns. Phone: a run of 7-15 digits joined only by spaces, '-',
// '.', '(', ')' or '+', not an ISO date. IBAN: 2 letters, 2 digits, then groups of 4
// letters/digits. URL: http:// or https://.
class DetailScanner {
public:
    static std::vector<Detail> scan(const std::string& text, const std::set<DetailKind>& kinds);
};

}  // namespace sandbox
