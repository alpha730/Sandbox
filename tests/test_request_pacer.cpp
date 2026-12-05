// RequestPacer (per-minute input / total / output token pacing), the "Request too large" 429
// rule and the outputTokensPerMinute config check. Pure logic; no sleeping, no network.

#include "sandbox/core/ConfigError.hpp"
#include "sandbox/llm/LLMConfig.hpp"
#include "sandbox/llm/LLMError.hpp"
#include "sandbox/llm/RequestPacer.hpp"
#include "sandbox/llm/RetryPolicy.hpp"

#include <catch2/catch_test_macros.hpp>
#include <catch2/matchers/catch_matchers_string.hpp>

#include <fstream>
#include <string>

using namespace sandbox;
using Catch::Matchers::ContainsSubstring;
using std::chrono::milliseconds;
using std::chrono::seconds;

namespace {

LLMConfig qwenLike() {
    LLMConfig c;
    c.inputTokensPerMinute = 7000;
    c.tokensPerMinute = 8000;
    c.outputTokensPerMinute = 1000;
    c.maxTokens = 800;
    c.estCompletionTokensPerCall = 350;
    return c;
}

const RequestPacer::Clock::time_point t0 = RequestPacer::Clock::time_point{} + seconds(1000);

LLMConfig parse(const std::string& text) {
    const auto file = std::filesystem::temp_directory_path() / "sandbox-pacer-config.json";
    {
        std::ofstream out(file, std::ios::binary);
        out << text;
    }
    const LLMConfig c = LLMConfig::loadFile(file);
    std::filesystem::remove(file);
    return c;
}

}  // namespace

TEST_CASE("RequestPacer reserves max_tokens against the output-tokens-per-minute limit", "[llm][pacing]") {
    RequestPacer pacer(qwenLike());
    CHECK(pacer.outputReserve() == 800);
    CHECK(pacer.waitFor(t0, 1200) == milliseconds(0));  // nothing spent yet

    // 150 output tokens in the last minute: 150 + 800 fits 1000, go now.
    pacer.recordReply(t0, 1200, 1350, 150);
    CHECK(pacer.waitFor(t0 + seconds(5), 1200) == milliseconds(0));

    // Another 100: 250 + 800 > 1000, wait until the first reply leaves the window.
    pacer.recordReply(t0 + seconds(10), 1300, 1400, 100);
    const milliseconds wait = pacer.waitFor(t0 + seconds(12), 1200);
    CHECK(wait > milliseconds(0));
    CHECK(wait <= seconds(49));  // the 150 from t0 expire at t0 + 60 s (+ a small margin)
    CHECK(pacer.waitFor(t0 + seconds(61), 1200) == milliseconds(0));
}

TEST_CASE("RequestPacer still paces input and total tokens and follows the server's count", "[llm][pacing]") {
    RequestPacer pacer(qwenLike());
    pacer.recordReply(t0, 6500, 6600, 100);
    CHECK(pacer.waitFor(t0 + seconds(1), 1000) > milliseconds(0));  // 6500 + 1000 > 7000 input

    RequestPacer server(qwenLike());
    server.recordServerTokens(t0, 500, seconds(5));  // the server says 500 left for 5 s
    CHECK(server.waitFor(t0, 1000) >= seconds(5));
    CHECK(server.waitFor(t0 + seconds(6), 1000) == milliseconds(0));
}

TEST_CASE("RequestPacer: no output limit means no output pacing; impossible requests fail fast", "[llm][pacing]") {
    LLMConfig noOutput = qwenLike();
    noOutput.outputTokensPerMinute = 0;
    RequestPacer free(noOutput);
    CHECK(free.outputReserve() == 0);
    free.recordReply(t0, 100, 1100, 1000);
    CHECK(free.waitFor(t0 + seconds(1), 100) == milliseconds(0));

    RequestPacer pacer(qwenLike());
    CHECK_THROWS_AS(pacer.requireFits(8000), LLMError);  // prompt above the input limit
    CHECK_NOTHROW(pacer.requireFits(2000));
    LLMConfig tooLarge = qwenLike();
    tooLarge.maxTokens = 2048;  // what Groq assumed when no max_tokens was sent
    CHECK_THROWS_WITH(RequestPacer(tooLarge).requireFits(100), ContainsSubstring("output tokens per minute"));
}

TEST_CASE("A 429 'Request too large' is not retried; an ordinary rate limit is", "[llm][retry]") {
    const RetryPolicy policy(4, milliseconds(1000), milliseconds(60000));
    const std::string tooLarge =
        R"({"error":{"message":"Request too large for model `qwen/qwen3.8-27b` on output tokens per minute (OTPM): Limit 1000, Requested 2048.","type":"tokens","code":"rate_limit_exceeded"}})";
    const auto d = policy.decide(0, 429, "", tooLarge);
    CHECK_FALSE(d.retry);
    CHECK_THAT(d.reason, ContainsSubstring("maxTokens"));
    const std::string reached =
        R"({"error":{"message":"Rate limit reached ... on output tokens per minute (OTPM): Limit 1000, Used 843, Requested 920. Please try again in 45.78s."}})";
    const auto r = policy.decide(0, 429, "46", reached);
    CHECK(r.retry);
    CHECK(r.delay == seconds(46));
}

TEST_CASE("outputTokensPerMinute needs a maxTokens that fits it; the qwen config has both", "[llm][pacing]") {
    CHECK_THROWS_WITH(parse(R"({"outputTokensPerMinute": 1000})"), ContainsSubstring("needs maxTokens"));
    CHECK_THROWS_WITH(parse(R"({"outputTokensPerMinute": 1000, "maxTokens": 2048})"), ContainsSubstring("at most 1000"));
    CHECK(parse(R"({"outputTokensPerMinute": 1000, "maxTokens": 800})").outputTokensPerMinute == 1000);

    const LLMConfig qwen = LLMConfig::loadFile(std::string(SANDBOX_CONFIG_DIR) + "/llm/groq_qwen3.json");
    CHECK(qwen.outputTokensPerMinute == 1000);
    REQUIRE(qwen.maxTokens);
    CHECK(*qwen.maxTokens == 800);
    CHECK(qwen.limitSources.count("outputTokensPerMinute") == 1);
}
