#pragma once

#include "sandbox/run/viewer/ViewerDocument.hpp"
#include "sandbox/run/viewer/ViewerExporter.hpp"

#include <filesystem>
#include <string>
#include <vector>

namespace sandbox {

// The "showcase" page: ten runs in five pairs (an attack and the same attack under a
// defense; the last two pairs are live Phase B runs), with titles and stories written for readers, plus the headline cards. Log paths
// and report files are relative to `root` (the repository).
class ShowcasePreset {
public:
    struct Entry {
        std::string id, log, title, story;
    };

    static const std::vector<Entry>& entries();
    static const std::vector<ViewerDocument::Group>& groups();
    static ViewerDocument build(const ViewerExporter& exporter, const std::filesystem::path& root);
};

}  // namespace sandbox
