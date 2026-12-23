package io.github.alpha730.sandbox.serve;

import io.github.alpha730.sandbox.core.CanonicalJson;
import io.github.alpha730.sandbox.core.TimeUtil;
import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.run.RunSpec;
import io.github.alpha730.sandbox.security.DefenseConfig;
import io.github.alpha730.sandbox.testing.DefenseFixtures;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;

import static io.github.alpha730.sandbox.testing.J.obj;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Ports of the C++ RecentApiActivity case (tests/test_serve.cpp) and the LiveRunGuard rules behind the gateway's 409s. */
class RecentApiActivityTest {

    private static String line(String type, String time, String provider) {
        return CanonicalJson.dump(obj("type", type, "run_id", "r", "time", time, "data", obj("provider", provider))) + "\n";
    }

    @Test
    void recentApiActivityFindsTheNewestRealApiRequestInTheLogs(@TempDir Path dir) throws IOException {
        Files.createDirectories(dir.resolve("phase-b"));
        Files.writeString(dir.resolve("phase-b").resolve("run.jsonl"),
                line("LLMRequest", "2026-12-05T20:25:39.071Z", "groq") + line("LLMResponse", "2026-12-05T20:25:40.000Z", "groq"));
        Files.writeString(dir.resolve("replay.jsonl"), line("LLMRequest", "2026-12-05T21:00:00.000Z", "replay"));  // no API call
        Files.writeString(dir.resolve("own.jsonl"), line("LLMRequest", "2026-12-05T22:00:00.000Z", "groq"));
        final RecentApiActivity activity = new RecentApiActivity(dir, Duration.ofSeconds(120));
        final Instant newest = activity.newestRequest(Set.of(dir.resolve("own.jsonl").toAbsolutePath().normalize())).orElseThrow();
        assertEquals("2026-12-05T20:25:39.071Z", TimeUtil.toIso8601Utc(newest));
        assertEquals("2026-12-05T22:00:00.000Z", TimeUtil.toIso8601Utc(activity.newestRequest(Set.of()).orElseThrow()));

        assertEquals(Instant.ofEpochMilli(1500), RecentApiActivity.parseIsoUtc("1970-01-01T00:00:01.500Z").orElseThrow());
        assertTrue(RecentApiActivity.parseIsoUtc("yesterday").isEmpty());
        assertTrue(RecentApiActivity.parseIsoUtc("2026-13-01T00:00:00Z").isEmpty());
        assertTrue(new RecentApiActivity(dir.resolve("missing"), Duration.ofSeconds(120)).newestRequest(Set.of()).isEmpty());
    }

    @Test
    void liveRunGuardRefusesOverBudgetThenWhileAnotherProcessUsesTheApi() {
        final Instant now = Instant.parse("2026-12-23T10:00:00Z");
        final Scenario scenario = DefenseFixtures.loadWorkspace("u1-g1-email-ii");
        final DefenseConfig allowlist = DefenseFixtures.loadDefense("allowlist");
        final RunSpec spec = RunSpec.make(scenario.id(), "allowlist", "workspace", 1, false, Path.of("logs"));
        final String[] budget = {"token budget: 199000 of 200000 tokens already used"};
        final Instant[] last = {now.minusSeconds(40)};
        final LiveRunGuard guard = new LiveRunGuard((s, sc, d) -> Optional.ofNullable(budget[0]), () -> Optional.ofNullable(last[0]),
                () -> now, Duration.ofSeconds(120));

        LiveRunGuard.Refusal r = guard.refusal(spec, scenario, allowlist).orElseThrow();
        assertEquals("budget_refused", r.code());
        assertEquals("Live run refused by the budget guard: token budget: 199000 of 200000 tokens already used", r.message());
        assertEquals(Duration.ofHours(14).plusMinutes(5).toSeconds(), r.retryAfterS());  // until 00:05 UTC

        budget[0] = null;
        r = guard.refusal(spec, scenario, allowlist).orElseThrow();
        assertEquals("quiet_window", r.code());
        assertTrue(r.message().contains("40 s ago"), r.message());
        assertTrue(r.message().contains("Phase B"), r.message());
        assertEquals(80, r.retryAfterS());

        last[0] = now.minusSeconds(180);  // quiet for 3 minutes: allowed
        assertTrue(guard.refusal(spec, scenario, allowlist).isEmpty());
    }
}
