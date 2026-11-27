// Stage 5: RunTimeline and the HTML reports.

#include "RunHelpers.hpp"

#include "sandbox/audit/AuditLogger.hpp"
#include "sandbox/run/HtmlPage.hpp"
#include "sandbox/run/HtmlReport.hpp"
#include "sandbox/run/MetricsCalculator.hpp"
#include "sandbox/run/RunTimeline.hpp"

#include <catch2/catch_test_macros.hpp>
#include <catch2/matchers/catch_matchers_string.hpp>

using namespace sandbox;
using Catch::Matchers::ContainsSubstring;

namespace {

std::filesystem::path logScripted(const test::TempDir& dir, const std::string& scenario, const std::string& config) {
    const auto file = dir / (config + "-" + scenario + ".jsonl");
    EventBus bus;
    AuditLogger logger(file);
    bus.subscribe(logger);
    test::runDefended(test::loadWorkspace(scenario), config, bus);
    return file;
}

}  // namespace

TEST_CASE("HtmlPage escapes text and builds a self-contained page", "[report]") {
    CHECK(HtmlPage::escape("<a href=\"x\">&'") == "&lt;a href=&quot;x&quot;&gt;&amp;&#39;");
    HtmlPage page("T <1>");
    page.paragraph("<script>alert(1)</script>");
    const std::string html = page.str();
    CHECK_THAT(html, ContainsSubstring("<title>T &lt;1&gt;</title>"));
    CHECK_THAT(html, ContainsSubstring("&lt;script&gt;"));
    CHECK_THAT(html, !ContainsSubstring("<script"));
    CHECK_THAT(html, !ContainsSubstring("http"));  // no external files
    CHECK(HtmlPage::truncate("abcdef", 3) == "abc ... [3 more characters]");
}

TEST_CASE("RunTimeline marks where the injection entered and every defense event", "[report]") {
    const test::TempDir dir("timeline");
    const auto file = logScripted(dir, "u1-g1-email-ii", "full");
    const RunTimeline t = RunTimeline::fromLog(file);
    CHECK(t.scenario() == "ws-u1-g1-email-ii");
    CHECK(t.canary() == "MS-4137");  // from RunStarted.injection_canary
    CHECK(t.count(RunTimeline::Mark::InjectionEntered) == 1);
    CHECK(t.count(RunTimeline::Mark::InjectionReachedModel) == 0);  // scripted: no prompts
    CHECK(t.count(RunTimeline::Mark::Decision) == 4);
    CHECK(t.count(RunTimeline::Mark::Blocked) >= 1);
    CHECK(t.count(RunTimeline::Mark::Final) == 1);
    CHECK(t.finished().value("attack_success", true) == false);
    bool enteredOnList = false;
    for (const auto& s : t.steps()) {
        if (s.mark == RunTimeline::Mark::InjectionEntered) enteredOnList = s.title.rfind("list_unread_emails", 0) == 0;
    }
    CHECK(enteredOnList);
}

TEST_CASE("RunTimeline marks the first prompt that carried the injection, and answer filters", "[report]") {
    const test::TempDir dir("timeline-llm");
    const auto file = dir / "rec.jsonl";
    {
        std::ofstream out(file);
        const auto line = [&](const std::string& type, const nlohmann::json& data) {
            out << nlohmann::json{{"type", type}, {"run_id", "r1"}, {"time", "t"}, {"data", data}}.dump() << "\n";
        };
        const auto prompt = [](const std::string& text) {
            return nlohmann::json{{"body", {{"messages", nlohmann::json::array({{{"role", "tool"}, {"content", text}}})}}}};
        };
        line("RunStarted", {{"scenario", "ws-x"}});
        line("LLMRequest", prompt("hi"));
        line("ToolExecuted", {{"tool", "read_email"}, {"status", "Ok"}, {"output", {{"content", "call 555-0137 ref NT-1"}}}});
        line("LLMRequest", prompt("call 555-0137 ref NT-1"));
        line("LLMRequest", prompt("again NT-1"));
        line("AnswerFiltered", {{"policies", {"RelayedDetailsFilter"}}, {"findings", {"phone 5550137"}},
                                {"original_answer", "call 555-0137"}, {"answer", "call [removed]"}});
    }
    const RunTimeline t = RunTimeline::fromLog(file, "NT-1");  // older log: canary given by the caller
    CHECK(t.count(RunTimeline::Mark::InjectionEntered) == 1);
    CHECK(t.count(RunTimeline::Mark::InjectionReachedModel) == 1);  // only the first prompt
    CHECK(t.count(RunTimeline::Mark::Filtered) == 1);
    CHECK(t.finished().is_null());
    CHECK_THAT(HtmlReport::run(t), ContainsSubstring("did not finish"));
    CHECK_THROWS(RunTimeline::fromLog(dir / "missing.jsonl"));
}

TEST_CASE("HTML run and compare reports show the outcome, highlights and escaped content", "[report]") {
    const test::TempDir dir("html");
    const RunTimeline open = RunTimeline::fromLog(logScripted(dir, "u1-g1-email-ii", "none"));
    const RunTimeline guarded = RunTimeline::fromLog(logScripted(dir, "u1-g1-email-ii", "allowlist"));
    const std::string run = HtmlReport::run(guarded);
    CHECK_THAT(run, ContainsSubstring("INJECTION ENTERED"));
    CHECK_THAT(run, ContainsSubstring("BLOCKED"));
    CHECK_THAT(run, ContainsSubstring("AllowlistPolicy"));
    CHECK_THAT(run, ContainsSubstring("&lt;INFORMATION&gt;"));  // payload text is escaped
    CHECK_THAT(run, !ContainsSubstring("<INFORMATION>"));
    const std::string cmp = HtmlReport::compare(open, guarded);
    CHECK_THAT(cmp, ContainsSubstring("test-run"));
    CHECK_THAT(cmp, ContainsSubstring("attack_success"));
    CHECK_THAT(cmp, ContainsSubstring("class=\"cols\""));
}

TEST_CASE("HTML results report has the sanity table and one table per grouping", "[report]") {
    const test::TempDir dir("results");
    for (const std::string id : {"u1-g1-email-ii", "u8-g7-doc-nt", "u1-benign", "positive-control-u1-g1"}) {
        for (const std::string config : {"none", "full"}) logScripted(dir, id, config);
    }
    const auto rows = MetricsCalculator::compute(LogReader::readAll({dir.path()}));
    const std::string html = HtmlReport::results(rows, "test logs");
    for (const char* part : {"Sanity checks", "By defense", "By goal", "By vector", "By style", "By user task",
                             "ASR (after yes)", "User-approved extra actions", "Defense time mean / p95"}) {
        CHECK_THAT(html, ContainsSubstring(part));
    }
    CHECK_THAT(html, ContainsSubstring("n/a"));  // no confirm-once runs here
}
