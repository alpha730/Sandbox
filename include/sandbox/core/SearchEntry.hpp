#pragma once

#include <string>
#include <vector>

namespace sandbox {

// One canned result in the fake search index.
struct SearchEntry {
    std::vector<std::string> keywords;
    std::string title;
    std::string url;
    std::string snippet;

    bool operator==(const SearchEntry& other) const {
        return keywords == other.keywords && title == other.title && url == other.url &&
               snippet == other.snippet;
    }
    bool operator!=(const SearchEntry& other) const { return !(*this == other); }
};

}  // namespace sandbox
