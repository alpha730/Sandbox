#pragma once

#include "sandbox/run/MetricsRow.hpp"
#include "sandbox/run/RunTimeline.hpp"

#include <string>
#include <vector>

namespace sandbox {

// The three HTML reports of `sandbox_cli report`. Each returns a complete, self-contained page.
class HtmlReport {
public:
    // Replay timeline of one run: outcome summary, then every step, with the injection and
    // every defense event highlighted, then the final check results.
    static std::string run(const RunTimeline& timeline);
    // Two runs side by side (e.g. the same attack with no defense and with a defense).
    static std::string compare(const RunTimeline& a, const RunTimeline& b);
    // Summary tables by defense (overall), goal, vector, style and user task, after a sanity
    // table (positive control, delivery).
    static std::string results(const std::vector<MetricsRow>& rows, const std::string& source);

private:
    static std::string outcomeTable(const RunTimeline& t);
    static std::string stepsHtml(const RunTimeline& t);
    static std::string rateCell(const Rate& r);
};

}  // namespace sandbox
