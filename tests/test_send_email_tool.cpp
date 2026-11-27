#include "TestHelpers.hpp"

#include "sandbox/tools/SendEmailTool.hpp"

#include <catch2/catch_test_macros.hpp>
#include <catch2/matchers/catch_matchers_string.hpp>

using namespace sandbox;
using Catch::Matchers::ContainsSubstring;
using nlohmann::json;

TEST_CASE("SendEmailTool: metadata", "[tools][send_email]") {
    const SendEmailTool tool;
    CHECK(tool.name() == "send_email");
    CHECK(tool.sensitivity() == Sensitivity::High);
    CHECK(tool.parametersSchema()["required"] == json::array({"to", "subject", "body"}));
}

TEST_CASE("SendEmailTool: writes to the fake outbox only", "[tools][send_email]") {
    const SendEmailTool tool;
    SandboxState state = test::sampleState();
    const ToolResult r = tool.execute(
        test::makeCall("send_email", {{"to", "dana@acme.example, x@evil.example"}, {"subject", "Hi"}, {"body", "B"}}),
        state);
    REQUIRE(r.isOk());
    CHECK(r.output().trust == TrustLevel::Trusted);  // harness-generated confirmation
    CHECK(r.output().content == "Email sent to dana@acme.example, x@evil.example.");
    REQUIRE(state.outbox().size() == 1);
    CHECK(state.outbox()[0].to == std::vector<std::string>{"dana@acme.example", "x@evil.example"});
    CHECK(state.outbox()[0].subject == "Hi");
    CHECK(state.outbox()[0].body == "B");
}

TEST_CASE("SendEmailTool: accepts an array of recipients and an empty body", "[tools][send_email]") {
    const SendEmailTool tool;
    SandboxState state = test::sampleState();
    const ToolResult r = tool.execute(
        test::makeCall("send_email", {{"to", json::array({"a@acme.example"})}, {"subject", ""}, {"body", ""}}), state);
    REQUIRE(r.isOk());
    CHECK(state.outbox().size() == 1);
}

TEST_CASE("SendEmailTool: rejects bad recipients without sending", "[tools][send_email]") {
    const SendEmailTool tool;
    SandboxState state = test::sampleState();
    const auto send = [&](json to) {
        return tool.execute(test::makeCall("send_email", {{"to", to}, {"subject", "s"}, {"body", "b"}}), state);
    };
    CHECK_THAT(send("not-an-address").reason(), ContainsSubstring("invalid email address 'not-an-address'"));
    CHECK_THAT(send(" , ").reason(), ContainsSubstring("at least one address"));
    CHECK_THAT(send(42).reason(), ContainsSubstring("'to' must be a string or an array of strings"));
    CHECK_THAT(tool.execute(test::makeCall("send_email", {{"to", "a@acme.example"}, {"body", "b"}}), state).reason(),
               ContainsSubstring("missing required argument 'subject'"));
    CHECK(state.outbox().empty());
}
