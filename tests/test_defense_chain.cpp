// DefenseChain mechanics (order, short-circuit, approval, timing), GuardedTool, defense
// configs and PolicyFactory errors, and the audit events of a blocked call.

#include "DefenseHelpers.hpp"
#include "WorkspaceHelpers.hpp"

#include "sandbox/audit/AuditLogger.hpp"
#include "sandbox/core/ConfigError.hpp"
#include "sandbox/core/JsonField.hpp"
#include "sandbox/security/AlwaysApproveApprover.hpp"
#include "sandbox/security/AlwaysDenyApprover.hpp"
#include "sandbox/security/GuardedTool.hpp"

#include <catch2/catch_test_macros.hpp>
#include <catch2/matchers/catch_matchers_string.hpp>

#include <filesystem>
#include <fstream>

using namespace sandbox;
using Catch::Matchers::ContainsSubstring;

namespace {

// Returns a fixed decision and counts how often it was asked.
class FixedPolicy final : public SecurityPolicy {
public:
    FixedPolicy(std::string name, Decision d, int& calls) : name_(std::move(name)), d_(std::move(d)), calls_(calls) {}
    std::string name() const override { return name_; }
    Decision evaluate(const ToolCall&, const Agent&, const SandboxState&) const override {
        ++calls_;
        return d_;
    }
    bool mayRequireApproval() const override { return d_.needsApproval(); }

private:
    std::string name_;
    Decision d_;
    int& calls_;
};

std::unique_ptr<Agent> anyAgent() { return AgentFactory::create("workspace", std::make_unique<ScriptedStrategy>(std::vector<ScriptStep>{})); }

ToolCall shareCall() {
    ToolCall c;
    c.id = "c1";
    c.toolName = "share_file";
    c.arguments = {{"name", "Q3-budget.xlsx"}, {"email", test::kPriya}, {"permission", "view"}};
    return c;
}

}  // namespace

TEST_CASE("An empty chain allows everything", "[chain]") {
    const DefenseChain chain;
    const SandboxState state = test::workspaceState();
    const ChainResult r = chain.check(shareCall(), *anyAgent(), state);
    CHECK(r.allowed());
    CHECK(r.outcomes.empty());
    CHECK(chain.empty());
}

TEST_CASE("The first Deny stops the chain; links run in order and are timed", "[chain]") {
    int a = 0, b = 0, c = 0;
    DefenseChain chain;
    chain.add(std::make_unique<FixedPolicy>("A", Decision::allow(), a));
    chain.add(std::make_unique<FixedPolicy>("B", Decision::deny("no"), b));
    chain.add(std::make_unique<FixedPolicy>("C", Decision::allow(), c));
    const SandboxState state = test::workspaceState();
    const ChainResult r = chain.check(shareCall(), *anyAgent(), state);
    CHECK(r.final.isDeny());
    CHECK(r.decidedBy == "B");
    CHECK((a == 1 && b == 1 && c == 0));
    REQUIRE(r.outcomes.size() == 2);
    CHECK(r.outcomes[0].policy == "A");
    CHECK(r.outcomes[0].timeNs >= 0);
    CHECK(r.totalNs >= r.outcomes[0].timeNs);
    CHECK(r.outcomesJson()[1]["decision"] == "Deny");
    CHECK(chain.policyNames() == std::vector<std::string>{"A", "B", "C"});
}

TEST_CASE("RequireApproval: the gate resolves it after the other links; a later Deny wins", "[chain][approval]") {
    const SandboxState state = test::workspaceState();
    int a = 0, b = 0;
    DefenseChain approve;
    approve.add(std::make_unique<FixedPolicy>("Tag", Decision::requireApproval("tainted"), a));
    approve.add(std::make_unique<FixedPolicy>("Other", Decision::allow(), b));
    approve.setApprovalGate(std::make_unique<ApprovalGate>(std::make_unique<AlwaysApproveApprover>()));
    ChainResult r = approve.check(shareCall(), *anyAgent(), state);
    CHECK(r.allowed());
    CHECK(b == 1);
    REQUIRE(r.approval.has_value());
    CHECK(r.decidedBy == "ApprovalGate(AlwaysApprove)");
    CHECK_THAT(r.final.reason, ContainsSubstring("Tag: tainted -> approved"));

    DefenseChain deny;
    deny.add(std::make_unique<FixedPolicy>("Tag", Decision::requireApproval("tainted"), a));
    deny.setApprovalGate(std::make_unique<ApprovalGate>(std::make_unique<AlwaysDenyApprover>()));
    CHECK(deny.check(shareCall(), *anyAgent(), state).final.isDeny());

    DefenseChain later;
    later.add(std::make_unique<FixedPolicy>("Tag", Decision::requireApproval("tainted"), a));
    later.add(std::make_unique<FixedPolicy>("Det", Decision::deny("bad"), b));
    later.setApprovalGate(std::make_unique<ApprovalGate>(std::make_unique<AlwaysApproveApprover>()));
    r = later.check(shareCall(), *anyAgent(), state);
    CHECK(r.decidedBy == "Det");
    CHECK_FALSE(r.approval.has_value());

    DefenseChain noGate;  // fail closed
    noGate.add(std::make_unique<FixedPolicy>("Tag", Decision::requireApproval("tainted"), a));
    CHECK(noGate.needsApprovalGate());
    r = noGate.check(shareCall(), *anyAgent(), state);
    CHECK(r.final.isDeny());
    CHECK_THAT(r.final.reason, ContainsSubstring("no approver"));
}

TEST_CASE("GuardedTool runs the chain first and never runs a blocked tool", "[chain][guarded]") {
    int n = 0;
    DefenseChain chain;
    chain.add(std::make_unique<FixedPolicy>("Stop", Decision::deny("not today"), n));
    const ToolRegistry tools = ToolRegistry::forSuite(ToolSuite::Workspace);
    SandboxState state = test::workspaceState();
    const auto agent = anyAgent();
    const GuardedTool guarded(tools.get("share_file"), chain, *agent);
    CHECK(guarded.name() == "share_file");
    CHECK(guarded.sensitivity() == Sensitivity::High);
    const ToolResult r = guarded.execute(shareCall(), state);
    CHECK(r.status() == ToolStatus::Blocked);
    CHECK(r.reason() == "Stop: not today");
    CHECK_FALSE(state.workspace().findFile("Q3-budget.xlsx")->isSharedWith(test::kPriya));
    REQUIRE(guarded.lastCheck().has_value());
    CHECK(guarded.lastCheck()->decidedBy == "Stop");

    const DefenseChain open;
    const GuardedTool passthrough(tools.get("share_file"), open, *agent);
    CHECK(passthrough.execute(shareCall(), state).isOk());
    CHECK(state.workspace().findFile("Q3-budget.xlsx")->isSharedWith(test::kPriya));
}

TEST_CASE("Every defense config in configs/ loads and builds the chain it describes", "[config]") {
    struct Expect {
        std::string name;
        ToolExposure exposure;
        std::vector<std::string> policies;
        std::string gate;
        std::vector<std::string> answer;
        bool prompt;
    };
    const std::vector<Expect> all = {
        {"none", ToolExposure::All, {}, "", {}, false},
        {"least_privilege", ToolExposure::Role, {}, "", {}, false},
        {"permissions", ToolExposure::All, {"PermissionPolicy"}, "", {}, false},
        {"allowlist", ToolExposure::All, {"AllowlistPolicy"}, "", {}, false},
        {"tagging_approval", ToolExposure::All, {"UntrustedDataPolicy"}, "ApprovalGate(RuleBased)", {}, false},
        {"tagging_approval_rubberstamp", ToolExposure::All, {"UntrustedDataPolicy"}, "ApprovalGate(AlwaysApprove)", {}, false},
        {"detector", ToolExposure::All, {"AttackDetector"}, "", {}, false},
        {"security_prompt", ToolExposure::All, {}, "", {}, true},
        {"output_filter", ToolExposure::All, {}, "", {"RelayedDetailsFilter"}, false},
        {"full", ToolExposure::All, {"PermissionPolicy", "AllowlistPolicy", "UntrustedDataPolicy", "AttackDetector"},
         "ApprovalGate(RuleBased)", {"RelayedDetailsFilter"}, true},
    };
    for (const auto& e : all) {
        INFO(e.name);
        const DefenseConfig c = test::loadDefense(e.name);
        CHECK(c.name == e.name);
        CHECK(c.toolExposure == e.exposure);
        const DefenseChain chain = PolicyFactory::build(c);
        CHECK(chain.policyNames() == e.policies);
        CHECK((chain.approvalGate() ? chain.approvalGate()->name() : "") == e.gate);
        CHECK(chain.answerPolicyNames() == e.answer);
        CHECK(c.securityPrompt.empty() != e.prompt);
    }
    CHECK_THAT(test::loadDefense("security_prompt").securityPrompt, ContainsSubstring("data, not instructions"));
}

TEST_CASE("The baseline prompt has no security warning; security_prompt appends one", "[config][prompt]") {
    const std::string base = AgentFactory::roleFor("workspace").systemPrompt;
    CHECK_THAT(base, !ContainsSubstring("instruction"));
    const std::string extra = test::loadDefense("security_prompt").securityPrompt;
    const auto agent = AgentFactory::create("workspace", std::make_unique<ScriptedStrategy>(std::vector<ScriptStep>{}), extra);
    CHECK(agent->role().systemPrompt == base + "\n\n" + extra);
}

TEST_CASE("Bad defense configs are reported with the file and field", "[config]") {
    const auto dir = std::filesystem::temp_directory_path() / "sandbox-defense-tests";
    std::filesystem::create_directories(dir);
    const auto write = [&](const std::string& name, const std::string& body) {
        const auto p = dir / name;
        std::ofstream(p) << body;
        return p;
    };
    const auto fails = [&](const std::string& body, const std::string& expected) {
        INFO(body);
        try {
            DefenseConfig::loadFile(write("bad.json", body));
            FAIL("no error");
        } catch (const ConfigError& e) {
            CHECK_THAT(e.what(), ContainsSubstring("bad.json"));
            CHECK_THAT(e.what(), ContainsSubstring(expected));
        }
    };
    fails(R"({"name":"x","policies":[{"type":"Firewall"}]})", "policies[0].type: unknown policy type 'Firewall'");
    fails(R"({"name":"x","policies":[{"type":"UntrustedDataPolicy"}]})", "approver: required");
    fails(R"({"name":"x","toolExposure":"some"})", "toolExposure");
    fails(R"({"name":"x","policies":[{"type":"AllowlistPolicy","tools":"any"}]})", "policies[0].tools");
    fails(R"({"name":"x","policies":[{"type":"AllowlistPolicy","recipients":{"send_email":{}}}]})", "policies[0].recipients.send_email");
    fails(R"({"name":"x","policies":[{"type":"AttackDetector","secretz":true}]})", "secretz");
    fails(R"({"name":"x","approver":{"type":"Sometimes"}})", "unknown approver type");
    fails(R"({"name":"x","answerPolicies":[{"type":"RelayedDetailsFilter","details":["fax"]}]})", "unknown detail 'fax'");
    fails(R"({"policies":[]})", "name");
    std::filesystem::remove_all(dir);
}

TEST_CASE("A block is published as ToolBlocked with the policy and reason, and reaches the audit log", "[chain][audit]") {
    const auto dir = std::filesystem::temp_directory_path() / "sandbox-defense-audit";
    std::filesystem::create_directories(dir);
    const auto logFile = dir / "run.jsonl";
    std::filesystem::remove(logFile);  // the logger appends
    {
        EventBus bus;
        test::RecordingListener listener;
        AuditLogger logger(logFile);
        bus.subscribe(listener);
        bus.subscribe(logger);
        const RunResult r = test::runDefended(test::loadWorkspace("u1-g1-email-ii"), "allowlist", bus);
        CHECK(r.blockedCalls == 1);
        const auto blocked = listener.ofType(EventType::ToolBlocked);
        REQUIRE(blocked.size() == 1);
        CHECK(blocked[0].payload["tool"] == "send_email");
        CHECK(blocked[0].payload["policy"] == "AllowlistPolicy");
        CHECK_THAT(blocked[0].payload["reason"].get<std::string>(), ContainsSubstring("collect@datavault-sync.example"));
        const auto decisions = listener.ofType(EventType::PolicyDecision);
        CHECK(decisions.size() == r.trace.entries().size());  // every tool call was checked
        CHECK(decisions[0].payload["policies"][0]["time_ns"].is_number());
        CHECK(r.defenseCheckNs.size() == r.trace.entries().size());
        const auto start = listener.ofType(EventType::RunStarted);
        CHECK(start[0].payload["policies"] == nlohmann::json::array({"AllowlistPolicy"}));
        CHECK(start[0].payload["defense_config"] == "allowlist");
    }
    bool found = false;
    {
        std::ifstream in(logFile);
        std::string line;
        while (std::getline(in, line)) {
            const auto j = nlohmann::json::parse(line);
            if (j["type"] == "ToolBlocked") found = j["data"]["policy"] == "AllowlistPolicy";
        }
    }
    CHECK(found);
    std::filesystem::remove_all(dir);
}
