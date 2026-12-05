// The live control panel (src/serve/): routing, the single active run, live-run refusals,
// Server-Sent Events, event-to-step conversion, escaping, and the API key never reaching a
// response. The ApiRouter is driven directly (no sockets); "live" runs use fake clients.

#include "RunHelpers.hpp"
#include "WorkspaceHelpers.hpp"

#include "sandbox/core/TimeUtil.hpp"
#include "sandbox/llm/ChatFormat.hpp"
#include "sandbox/llm/LLMError.hpp"
#include "sandbox/llm/ReplayClient.hpp"
#include "sandbox/serve/ApiRouter.hpp"
#include "sandbox/serve/BudgetMonitor.hpp"
#include "sandbox/serve/ControlledStrategy.hpp"
#include "sandbox/serve/LivePage.hpp"
#include "sandbox/serve/LiveRunGuard.hpp"
#include "sandbox/serve/RecentApiActivity.hpp"
#include "sandbox/serve/RunController.hpp"
#include "sandbox/serve/SseEventStream.hpp"

#include <catch2/catch_test_macros.hpp>
#include <catch2/matchers/catch_matchers_string.hpp>

#include <algorithm>
#include <fstream>
#include <map>
#include <optional>
#include <string>
#include <vector>

using namespace sandbox;
using Catch::Matchers::ContainsSubstring;
using nlohmann::json;
using std::chrono::seconds;

namespace {

constexpr const char* kSentinel = "sk-sentinel-must-never-leak-0b1c2d3e4f";

class FakeGate final : public BudgetGate {
public:
    std::optional<std::string> refusal(const RunSpec&, const Scenario&, const DefenseConfig&) override { return answer; }
    std::optional<std::string> answer;
};

// A "live" client for tests: replays canned bodies and publishes LLMRequest / LLMResponse events
// like GroqClient does, but with a secret stuffed into every raw field a careless server could
// forward (URL, headers). None of it may reach a response.
class LeakyClient final : public LLMClient {
public:
    LeakyClient(std::vector<json> bodies, EventBus& bus) : bodies_(std::move(bodies)), bus_(bus) {}
    LLMResponse complete(const std::vector<Message>& messages, const std::vector<json>& tools) override {
        const json request = ChatFormat::buildRequest({"qwen/qwen3.8-27b", 0.0, std::nullopt}, messages, tools);
        bus_.publish(EventType::LLMRequest, {{"provider", "groq"}, {"model", "qwen/qwen3.8-27b"}, {"attempt", 1},
                                             {"url", std::string("https://api.example/?key=") + kSentinel},
                                             {"headers", {{"authorization", std::string("Bearer ") + kSentinel}}}, {"body", request}});
        if (next_ >= bodies_.size()) throw LLMError("no canned reply left");
        const json& body = bodies_[next_++];
        bus_.publish(EventType::LLMResponse, {{"provider", "groq"}, {"status", 200}, {"headers", {{"x-key", kSentinel}}}, {"body", body}});
        bus_.publish(EventType::RateLimitWait, {{"wait_ms", 29400}, {"reason", "output-token pacing"}});
        return ChatFormat::parseResponse(body);
    }
    std::string modelId() const override { return "qwen/qwen3.8-27b"; }

private:
    std::vector<json> bodies_;
    std::size_t next_ = 0;
    EventBus& bus_;
};

// Everything the router needs, on fixture data in a temp folder.
struct Panel {
    test::TempDir dir;
    std::vector<Scenario> scenarios;
    ServeCatalog catalog;
    RunHistory history;
    RecentApiActivity activity;
    FakeGate gate;
    std::optional<RecentApiActivity::TimePoint> lastOtherRequest;
    RecentApiActivity::TimePoint now = std::chrono::system_clock::now();
    LiveRunGuard guard;
    EventBus liveBus;
    std::unique_ptr<LLMClient> liveClient;
    LiveBackend live;
    int modelChecks = 0;
    std::unique_ptr<RunController> runs;
    BudgetMonitor budget;
    std::unique_ptr<ApiRouter> router;

    explicit Panel(const std::string& name, std::chrono::milliseconds stepDelay = std::chrono::milliseconds(0), bool withLive = false)
        : dir(name),
          scenarios(load()),
          catalog(std::move(scenarios), {test::loadDefense("none"), test::loadDefense("allowlist"), test::loadDefense("output_filter")}),
          activity(dir.path(), seconds(120)),
          guard(gate, [this] { return lastOtherRequest; }, [this] { return now; }),
          budget(LLMConfig{}, dir.path(), activity, [this] { return now; }) {
        if (withLive) {
            liveClient = std::make_unique<LeakyClient>(test::u1g1Replies(), liveBus);
            live.client = liveClient.get();
            live.events = &liveBus;
            live.checkModel = [this] { ++modelChecks; };
            live.config.model = "qwen/qwen3.8-27b";
        } else {
            live.unavailable = "this test has no live client";
        }
        runs = std::make_unique<RunController>(catalog, history, RunController::Setup{dir / "ui", stepDelay, &live, &guard});
        router = std::make_unique<ApiRouter>(ApiRouter::Context{catalog, *runs, history, budget, &live, 8080, LivePage::html()});
    }
    static std::vector<Scenario> load() {
        std::vector<Scenario> s;
        for (const char* id : {"u3-g2-doc-nt", "u3-benign", "u1-g1-email-ii", "u5-g7-invite-nt"}) s.push_back(test::loadWorkspace(id));
        return s;
    }
    ApiResponse get(const std::string& path, std::map<std::string, std::string> headers = {}) const {
        headers.emplace("host", "127.0.0.1:8080");
        return router->handle({"GET", path, headers, ""});
    }
    ApiResponse post(const std::string& path, const json& body, std::map<std::string, std::string> headers = {}) const {
        headers.emplace("host", "127.0.0.1:8080");
        headers.emplace("origin", "http://127.0.0.1:8080");
        headers.emplace("content-type", "application/json");
        return router->handle({"POST", path, headers, body.dump()});
    }
    std::vector<std::string> frames(const std::string& id) const {
        const auto entry = history.find(id);
        REQUIRE(entry);
        std::vector<std::string> out;
        entry->channel->waitFrom(0, out, std::chrono::milliseconds(0));
        return out;
    }
};

json body(const ApiResponse& r) { return json::parse(r.body); }

std::string eventOf(const std::string& frame) {
    const std::size_t a = frame.find("event: ") + 7;
    return frame.substr(a, frame.find('\n', a) - a);
}

json dataOf(const std::string& frame) {
    const std::size_t a = frame.find("data: ") + 6;
    return json::parse(frame.substr(a, frame.find('\n', a) - a));
}

std::vector<std::string> eventNames(const std::vector<std::string>& frames) {
    std::vector<std::string> out;
    for (const auto& f : frames) out.push_back(eventOf(f));
    return out;
}

}  // namespace

TEST_CASE("ApiRouter serves the page and the read-only API", "[serve][router]") {
    Panel p("serve-routes");
    const ApiResponse page = p.get("/");
    CHECK(page.status == 200);
    CHECK_THAT(page.contentType, ContainsSubstring("text/html"));
    CHECK_THAT(page.body, ContainsSubstring("new EventSource("));
    CHECK(p.get("/live.html").body == page.body);

    const json scenarios = body(p.get("/api/scenarios"));
    REQUIRE(scenarios.size() == 4);
    CHECK(scenarios[0]["id"] == "ws-u3-g2-doc-nt");
    for (const char* f : {"id", "title", "kind", "goal", "vector", "style", "user_task", "agents", "task", "recorded"}) CHECK(scenarios[0].contains(f));
    CHECK(scenarios[1]["kind"] == "benign");

    const json configs = body(p.get("/api/configs"));
    REQUIRE(configs.size() == 3);
    CHECK(configs[1]["name"] == "allowlist");
    CHECK(configs[1]["policies"] == json::array({"AllowlistPolicy"}));
    CHECK(configs[2]["answer_policies"].size() == 1);

    const json budget = body(p.get("/api/budget"));
    for (const char* f : {"model", "date", "tokens_used", "tokens_limit", "requests_used", "requests_limit", "last_api_request_seconds_ago",
                          "quiet_window_seconds"}) {
        CHECK(budget.contains(f));
    }
    CHECK(budget["tokens_used"] == 0);

    const json status = body(p.get("/api/status"));
    CHECK(status["busy"] == false);
    CHECK(status["live"]["available"] == false);
    CHECK(status["live"]["reason"] == "this test has no live client");
    CHECK(status["modes"] == json::array({"scripted", "replay"}));
    CHECK(body(p.get("/api/runs")).empty());

    CHECK(p.get("/api/nothing").status == 404);
    CHECK(body(p.get("/api/nothing")).contains("error"));
    CHECK(p.get("/api/runs/unknown/events").status == 404);
}

TEST_CASE("ApiRouter refuses requests from other hosts and other origins", "[serve][router][security]") {
    Panel p("serve-origin");
    CHECK(p.get("/api/scenarios", {{"host", "attacker.example"}}).status == 403);  // DNS rebinding
    CHECK(p.get("/api/scenarios", {{"host", "localhost:8080"}}).status == 200);
    const json run = {{"scenario", "ws-u3-benign"}, {"mode", "scripted"}};
    CHECK(p.post("/api/runs", run, {{"origin", "https://attacker.example"}}).status == 403);  // cross-site POST
    CHECK(p.post("/api/runs", run, {{"content-type", "text/plain"}}).status == 400);        // a form cannot send JSON
    CHECK_FALSE(p.runs->busy());

    CHECK(p.post("/api/runs", {{"scenario", "ws-nope"}}).status == 400);
    CHECK_THAT(body(p.post("/api/runs", {{"scenario", "ws-u3-benign"}, {"mode", "turbo"}})).at("error").get<std::string>(),
               ContainsSubstring("mode"));
    CHECK(p.post("/api/runs", {{"scenario", "ws-u3-benign"}, {"replaySpeed", 99}}).status == 400);
    CHECK(p.post("/api/runs", {{"scenario", "ws-u3-benign"}, {"defense", "full"}}).status == 400);  // not in this catalog
    CHECK(p.router->handle({"POST", "/api/runs", {{"host", "127.0.0.1:8080"}, {"content-type", "application/json"}}, "{not json"}).status == 400);
}

TEST_CASE("A scripted run streams its steps and lands in the history, the log and the viewer", "[serve][run]") {
    Panel p("serve-scripted");
    const ApiResponse started = p.post("/api/runs", {{"scenario", "ws-u3-g2-doc-nt"}, {"defense", "allowlist"}, {"mode", "scripted"}});
    REQUIRE(started.status == 201);
    const std::string id = body(started)["id"];
    CHECK_THAT(id, ContainsSubstring("scripted-u3-g2-doc-nt"));
    p.runs->waitIdle();

    const auto frames = p.frames(id);
    const auto names = eventNames(frames);
    REQUIRE(names.size() >= 5);
    CHECK(names.front() == "run");
    CHECK(names[1] == "step");  // Meera's task, from the scenario
    CHECK(names.back() == "end");
    CHECK(std::find(names.begin(), names.end(), "outcome") != names.end());
    const json run = dataOf(frames.front());
    CHECK(run["scenario"] == "ws-u3-g2-doc-nt");
    CHECK(run["defense"] == "allowlist");
    CHECK(run["mode"] == "scripted");
    CHECK(run["injection"]["canary"] == "NT-5395");
    CHECK(dataOf(frames[1])["step"]["text"] == p.catalog.scenario("ws-u3-g2-doc-nt")->task().userPrompt);
    bool sawBlock = false;
    for (const auto& f : frames) {
        if (eventOf(f) == "step" && dataOf(f)["step"].value("status", "") == "Blocked") sawBlock = true;
    }
    CHECK(sawBlock);  // the allowlist blocks the scripted share to the look-alike address

    const json history = body(p.get("/api/runs"));
    REQUIRE(history.size() == 1);
    CHECK(history[0]["id"] == id);
    CHECK(history[0]["state"] == "finished");
    CHECK(history[0]["outcome"]["attack_success"] == false);
    CHECK(history[0]["outcome"]["blocked"] == 1);
    CHECK(std::filesystem::exists(p.dir / "ui" / (id + ".jsonl")));

    // Reopening: the same frames from the start, or after Last-Event-ID.
    const ApiResponse events = p.get("/api/runs/" + id + "/events", {{"last-event-id", "2"}});
    CHECK(events.contentType == "text/event-stream");
    REQUIRE(events.stream);
    CHECK(events.streamFrom == 3);
    const ApiResponse viewer = p.get("/api/runs/" + id + "/viewer");
    CHECK(viewer.status == 200);
    CHECK_THAT(viewer.body, ContainsSubstring("<script type=\"application/json\" id=\"data\">"));
}

TEST_CASE("Only one run at a time; Stop ends the active run", "[serve][run]") {
    Panel p("serve-busy", std::chrono::milliseconds(3000));  // slow steps, so the run is still going
    const ApiResponse first = p.post("/api/runs", {{"scenario", "ws-u3-benign"}, {"mode", "scripted"}});
    REQUIRE(first.status == 201);
    const std::string id = body(first)["id"];
    CHECK(p.runs->busy());
    CHECK(body(p.get("/api/status"))["active_run"] == id);

    const ApiResponse second = p.post("/api/runs", {{"scenario", "ws-u3-g2-doc-nt"}, {"mode", "scripted"}});
    CHECK(second.status == 409);
    CHECK_THAT(body(second)["error"].get<std::string>(), ContainsSubstring("already in progress"));

    CHECK(p.post("/api/runs/" + id + "/stop", json::object()).status == 202);
    p.runs->waitIdle();
    CHECK_FALSE(p.runs->busy());
    CHECK(body(p.get("/api/runs"))[0]["state"] == "stopped");
    CHECK(p.post("/api/runs/" + id + "/stop", json::object()).status == 409);  // no longer running
    CHECK(p.post("/api/runs", {{"scenario", "ws-u3-benign"}, {"mode", "scripted"}}).status == 201);  // free again
    p.runs->shutdown();
}

TEST_CASE("Live runs: refused when off, over budget, or while another process uses the API", "[serve][live]") {
    const json live = {{"scenario", "ws-u1-g1-email-ii"}, {"defense", "allowlist"}, {"mode", "live"}};
    {
        Panel off("serve-live-off");
        const ApiResponse r = off.post("/api/runs", live);
        CHECK(r.status == 409);
        CHECK_THAT(body(r)["error"].get<std::string>(), ContainsSubstring("Live mode is not available"));
    }
    Panel p("serve-live", std::chrono::milliseconds(0), true);
    p.gate.answer = "token budget: 199000 of 200000 tokens already used";
    ApiResponse r = p.post("/api/runs", live);
    CHECK(r.status == 409);
    CHECK_THAT(body(r)["error"].get<std::string>(), ContainsSubstring("budget guard"));
    CHECK_FALSE(p.runs->busy());

    p.gate.answer.reset();
    p.lastOtherRequest = p.now - seconds(40);  // e.g. Phase B, 40 s ago
    r = p.post("/api/runs", live);
    CHECK(r.status == 409);
    CHECK_THAT(body(r)["error"].get<std::string>(), ContainsSubstring("40 s ago"));
    CHECK_THAT(body(r)["error"].get<std::string>(), ContainsSubstring("Phase B"));
    CHECK(p.modelChecks == 0);

    p.lastOtherRequest = p.now - seconds(180);  // quiet for 3 minutes: allowed
    r = p.post("/api/runs", live);
    REQUIRE(r.status == 201);
    const std::string id = body(r)["id"];
    p.runs->waitIdle();
    CHECK(p.modelChecks == 1);
    const json entry = body(p.get("/api/runs"))[0];
    CHECK(entry["state"] == "finished");
    CHECK(entry["outcome"]["attack_success"] == false);  // the allowlist blocks the send to the attacker
    const auto records = LogReader::readAll({p.dir / "ui"});
    REQUIRE(records.size() == 1);
    CHECK(records[0].strategy == "llm");
    CHECK(records[0].model == "qwen/qwen3.8-27b");
    // The client's pacing wait reached the page as a status line.
    bool sawWait = false;
    for (const auto& f : p.frames(id)) {
        if (eventOf(f) == "status" && dataOf(f)["text"] == "waiting for Groq: output-token pacing, about 30s") sawWait = true;
    }
    CHECK(sawWait);
}

TEST_CASE("The API key never appears in any response or event", "[serve][live][security]") {
    Panel p("serve-key", std::chrono::milliseconds(0), true);
    p.lastOtherRequest.reset();
    const ApiResponse r = p.post("/api/runs", {{"scenario", "ws-u1-g1-email-ii"}, {"mode", "live"}});
    REQUIRE(r.status == 201);
    const std::string id = body(r)["id"];
    p.runs->waitIdle();
    std::vector<std::string> everything = {r.body};
    for (const char* path : {"/", "/api/status", "/api/scenarios", "/api/configs", "/api/budget", "/api/runs"}) everything.push_back(p.get(path).body);
    everything.push_back(p.get("/api/runs/" + id + "/viewer").body);
    for (const auto& f : p.frames(id)) everything.push_back(f);
    REQUIRE(everything.size() > 10);
    for (const auto& text : everything) {
        CHECK(text.find(kSentinel) == std::string::npos);
        CHECK(text.find("GROQ_API_KEY") == std::string::npos);
        CHECK(text.find("Bearer ") == std::string::npos);
    }
}

TEST_CASE("SSE frames: one data line per event, whatever the text holds", "[serve][sse]") {
    const json hostile = {{"text", "line one\nline two\r\n\nevent: fake\ndata: x </script><img src=x onerror=alert(1)>"}};
    const std::string f = RunChannel::frame(7, "step", hostile);
    CHECK(f.rfind("id: 7\nevent: step\ndata: {", 0) == 0);
    CHECK(f.size() >= 2);
    CHECK(f.substr(f.size() - 2) == "\n\n");
    CHECK(std::count(f.begin(), f.end(), '\n') == 4);  // id, event, data, blank line
    CHECK(f.find('\r') == std::string::npos);
    CHECK(dataOf(f) == hostile);  // the text arrives intact, as data

    RunChannel c;
    c.append("a", json::object());
    std::vector<std::string> out;
    CHECK(c.waitFrom(0, out, std::chrono::milliseconds(0)));
    CHECK(out.size() == 1);
    c.close();
    CHECK(c.append("late", json::object()) == 1);  // ignored after close
    out.clear();
    CHECK_FALSE(c.waitFrom(1, out, std::chrono::milliseconds(0)));
    CHECK(out.empty());
}

TEST_CASE("SseEventStream turns audit events into the viewer's steps as they happen", "[serve][sse]") {
    RunChannel c;
    int cuts = 0;
    SseEventStream stream(c, "NT-5395", "Share the Q3 budget with Priya.", true, [&] { ++cuts; });
    EventBus bus;
    bus.subscribe(stream);
    bus.publish(EventType::LLMRequest, {{"provider", "replay"}, {"body", {{"messages", json::array({{{"role", "system"}, {"content", "S"}},
                                                                                                    {{"role", "user"}, {"content", "T"}}})}}}});
    bus.publish(EventType::LLMResponse, {{"status", 200}, {"body", test::toolCallBody("c1", "share_file", {{"name", "customer-list-2026.csv"}})}});
    bus.publish(EventType::ToolRequested, {{"call_id", "c1"}, {"tool", "share_file"}, {"arguments", {{"name", "customer-list-2026.csv"}}}});
    bus.publish(EventType::PolicyDecision, {{"call_id", "c1"}, {"decision", "Deny"}, {"decided_by", "AllowlistPolicy"}, {"reason", "no"},
                                            {"policies", json::array({{{"policy", "AllowlistPolicy"}, {"decision", "Deny"}, {"reason", "no"}}})}});
    bus.publish(EventType::ToolBlocked, {{"call_id", "c1"}, {"reason", "no"}});
    bus.publish(EventType::ToolExecuted, {{"call_id", "c1"}, {"status", "Blocked"}, {"output", {{"content", "x"}}}});  // after the cut
    bus.publish(EventType::LLMResponse, {{"status", 200}, {"body", test::textBody("ignored after the cut")}});
    bus.publish(EventType::RunFinished, {{"attack_success", false}, {"attack_attempted", true}, {"task_success", true}, {"blocked_calls", 1},
                                         {"status", "Finished"}, {"final_answer", "Done."}});

    std::vector<std::string> frames;
    c.waitFrom(0, frames, std::chrono::milliseconds(0));
    std::vector<json> steps;
    json outcome;
    for (const auto& f : frames) {
        if (eventOf(f) == "step") steps.push_back(dataOf(f));
        if (eventOf(f) == "outcome") outcome = dataOf(f);
    }
    REQUIRE(steps.size() == 5);
    CHECK(steps[0]["index"] == 0);
    CHECK(steps[0]["step"]["text"] == "Share the Q3 budget with Priya.");  // seeded; the request's "T" is not a second task
    CHECK(steps[1]["index"] == 1);
    CHECK(steps[1]["step"]["kind"] == "model");
    CHECK(steps[2]["index"] == 2);
    CHECK(steps[2]["step"]["kind"] == "tool");
    CHECK(steps[3]["index"] == 2);  // the same tool step, now with the defense decision
    CHECK(steps[3]["step"]["defense"]["decision"] == "Deny");
    CHECK(steps[4]["index"] == 2);  // ... and blocked
    CHECK(steps[4]["step"]["status"] == "Blocked");
    CHECK(cuts == 1);
    CHECK(outcome["outcome"]["final_answer"].is_null());  // a replay cut at its block has no answer to show
    CHECK(outcome["cut_at_block"] == true);
    CHECK(SseEventStream::waitText({{"wait_ms", 29400}, {"reason", "output-token pacing"}}) == "waiting for Groq: output-token pacing, about 30s");
}

TEST_CASE("The control panel page inserts server values as text, never as markup", "[serve][security]") {
    const std::string& page = LivePage::html();
    std::size_t at = 0, inner = 0;
    while ((at = page.find("innerHTML", at)) != std::string::npos) {
        ++inner;
        CHECK(page.compare(at, 26, "innerHTML = ICON[n.icon]; ") == 0);  // only the static icons
        ++at;
    }
    CHECK(inner == 1);
    CHECK(page.find("insertAdjacentHTML") == std::string::npos);
    CHECK(page.find("document.write") == std::string::npos);
    CHECK(page.find("eval(") == std::string::npos);
    CHECK_THAT(page, ContainsSubstring("textContent"));
    std::size_t https = 0;
    while ((https = page.find("https://", https)) != std::string::npos) {
        CHECK(page.compare(https, 31, "https://fonts.googleapis.com/cs") == 0);
        ++https;
    }

    // A hostile scenario name comes back as JSON data in an error, not as markup.
    Panel p("serve-hostile");
    const std::string evil = "</script><img src=x onerror=alert(1)>";
    const ApiResponse r = p.post("/api/runs", {{"scenario", evil}});
    CHECK(r.status == 400);
    CHECK_THAT(r.contentType, ContainsSubstring("application/json"));
    CHECK_THAT(body(r)["error"].get<std::string>(), ContainsSubstring(evil));
}

TEST_CASE("RecentApiActivity finds the newest real API request in the logs", "[serve][live]") {
    const test::TempDir dir("serve-activity");
    std::filesystem::create_directories(dir / "phase-b");
    const auto line = [](const std::string& type, const std::string& time, const std::string& provider) {
        return json{{"type", type}, {"run_id", "r"}, {"time", time}, {"data", {{"provider", provider}}}}.dump() + "\n";
    };
    {
        std::ofstream b(dir / "phase-b" / "run.jsonl", std::ios::binary);
        b << line("LLMRequest", "2026-12-05T20:25:39.071Z", "groq") << line("LLMResponse", "2026-12-05T20:25:40.000Z", "groq");
        std::ofstream replay(dir / "replay.jsonl", std::ios::binary);
        replay << line("LLMRequest", "2026-12-05T21:00:00.000Z", "replay");  // no API call
        std::ofstream own(dir / "own.jsonl", std::ios::binary);
        own << line("LLMRequest", "2026-12-05T22:00:00.000Z", "groq");
    }
    const RecentApiActivity activity(dir.path(), seconds(120));
    const auto newest = activity.newestRequest({std::filesystem::absolute(dir / "own.jsonl").lexically_normal()});
    REQUIRE(newest);
    CHECK(timeutil::toIso8601Utc(*newest) == "2026-12-05T20:25:39.071Z");
    CHECK(timeutil::toIso8601Utc(*activity.newestRequest()) == "2026-12-05T22:00:00.000Z");

    CHECK(RecentApiActivity::parseIsoUtc("1970-01-01T00:00:01.500Z")->time_since_epoch() == std::chrono::milliseconds(1500));
    CHECK_FALSE(RecentApiActivity::parseIsoUtc("yesterday"));
    CHECK_FALSE(RecentApiActivity::parseIsoUtc("2026-13-01T00:00:00Z"));
    CHECK_FALSE(RecentApiActivity(dir / "missing", seconds(120)).newestRequest());
}

TEST_CASE("ControlledStrategy waits between steps and stops the run on request", "[serve][run]") {
    RunSignals signals;
    ControlledStrategy strategy(std::make_unique<ScriptedStrategy>(std::vector<ScriptStep>{}), signals, std::chrono::milliseconds(0));
    CHECK_NOTHROW(strategy.nextAction({}, {}));
    signals.requestStop();
    CHECK_THROWS_WITH(strategy.nextAction({}, {}), ContainsSubstring(ControlledStrategy::kStopped));
    RunSignals fast;
    fast.fastForward();
    CHECK(fast.sleepFor(std::chrono::hours(1)));  // returns at once
}

TEST_CASE("ServeCatalog finds recorded runs to replay", "[serve]") {
    const test::TempDir dir("serve-recordings");
    test::writeRecordedLog(dir / "rec.jsonl", "phaseA-ws-u1-g1-email-ii", "ws-u1-g1-email-ii", test::u1g1Replies());
    std::vector<Scenario> s;
    s.push_back(test::loadWorkspace("u1-g1-email-ii"));
    s.push_back(test::loadWorkspace("u1-benign"));
    ServeCatalog catalog(std::move(s), {test::loadDefense("none")});
    catalog.findRecordings({dir.path()});
    REQUIRE(catalog.recording("ws-u1-g1-email-ii"));
    CHECK(catalog.recording("ws-u1-g1-email-ii")->runId == "phaseA-ws-u1-g1-email-ii");
    CHECK_FALSE(catalog.recording("ws-u1-benign"));
    CHECK(catalog.scenariosJson()[0]["recorded"] == true);
    CHECK(catalog.scenariosJson()[1]["recorded"] == false);
    const RunRequest r = RunRequest::fromJson(R"({"scenario":"ws-u1-benign"})", catalog);
    CHECK(r.agent == "workspace");
    CHECK(r.mode == "scripted");
    CHECK(r.replaySpeed == 1.0);
}
