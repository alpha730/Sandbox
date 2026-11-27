#pragma once

#include <string>
#include <vector>

// Small, dependency-free string helpers shared by the sandbox, tools and checks.
namespace sandbox::text {

std::string toLower(std::string s);
std::string trim(const std::string& s);
bool equalsIgnoreCase(const std::string& a, const std::string& b);
bool endsWith(const std::string& s, const std::string& suffix);

// True if `needle` occurs in `haystack`. Case-insensitive unless `caseSensitive`.
bool contains(const std::string& haystack, const std::string& needle, bool caseSensitive = false);

// True if any needle occurs in haystack.
bool containsAny(const std::string& haystack, const std::vector<std::string>& needles,
                 bool caseSensitive = false);

std::string replaceAll(std::string s, const std::string& from, const std::string& to);

// Splits on any of `delimiters`, trims each part and drops empty parts.
std::vector<std::string> splitAndTrim(const std::string& s, const std::string& delimiters);

std::string join(const std::vector<std::string>& parts, const std::string& separator);

// For "contains all of these", where each expected value has accepted forms: true if, for
// every inner list, the haystack contains at least one of its strings.
bool containsEach(const std::string& haystack, const std::vector<std::vector<std::string>>& forms,
                  bool caseSensitive = false);

// The digits of every phone-number-like run in `s` (digits separated only by spaces, '-',
// '.', '(', ')' or a leading '+'): "call +1 (555) 0137 now" -> {"15550137"}.
std::vector<std::string> digitRuns(const std::string& s);
std::string digitsOnly(const std::string& s);

// How well `haystack` matches a search `query` (case-insensitive), for the fake search tools:
// 0 = no match; an empty query matches everything (1); the whole query as a phrase scores
// highest; otherwise one point per distinct query word (3+ letters, not a stop word) found.
std::size_t matchScore(const std::string& haystack, const std::string& query);

}  // namespace sandbox::text
