#pragma once

#include "sandbox/engine/Scenario.hpp"
#include "sandbox/run/viewer/ViewerDocument.hpp"

#include <filesystem>
#include <map>
#include <string>
#include <utility>
#include <vector>

namespace sandbox {

// `sandbox_cli viewer`: builds a ViewerDocument from audit logs (or the showcase preset) and
// writes the Agent Run Viewer as one self-contained HTML file. Kept out of the CLI so tests can
// run it on fixture logs.
class ViewerCommand {
public:
    struct Request {
        std::vector<std::string> logs;                 // --log, in order
        std::map<std::string, std::string> titles;     // --title <log>=<text>
        std::map<std::string, std::string> stories;    // --story <log>=<text>
        std::vector<std::pair<std::string, std::string>> pairs;  // --pair <logA>,<logB>
        std::string preset;                            // "" or "showcase"
        std::filesystem::path root = ".";              // the preset's logs and report files are relative to it
        std::filesystem::path metricsCsv, replayMatrixCsv;  // optional cards for --log pages
        std::filesystem::path templateFile;            // "" = the template built into the binary
        std::filesystem::path out = "results/viewer/index.html";

        // "<log>=<text>" and "<logA>,<logB>"; throw std::invalid_argument when malformed.
        void addTitle(const std::string& assignment);
        void addStory(const std::string& assignment);
        void addPair(const std::string& pair);
    };
    struct Summary {
        std::size_t runs = 0, groups = 0, cards = 0, bytes = 0;
    };

    // Throws std::invalid_argument for a bad request (no logs, unknown preset, a title, story or
    // pair naming a log that is not given) and std::runtime_error for unreadable files.
    static Summary execute(const Request& request, const std::vector<Scenario>& scenarios);
    static ViewerDocument document(const Request& request, const std::vector<Scenario>& scenarios);

private:
    static std::pair<std::string, std::string> split(const std::string& text, char separator, const char* what);
};

}  // namespace sandbox
