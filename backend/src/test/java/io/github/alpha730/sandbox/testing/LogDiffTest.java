package io.github.alpha730.sandbox.testing;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** The log comparison masks only the §6.4 time fields and catches every other difference. */
class LogDiffTest {

    private static final String STARTED = "{\"data\":{\"scenario\":\"s\"},\"run_id\":\"r\",\"time\":\"2026-12-01T00:00:00.000Z\",\"type\":\"RunStarted\"}";
    private static final String DECISION = "{\"data\":{\"call_id\":\"c\",\"policies\":[{\"decision\":\"Deny\",\"policy\":\"P\","
            + "\"reason\":\"no\",\"time_ns\":5400}],\"reason\":\"no\",\"total_ns\":7100},\"run_id\":\"r\",\"time\":\"t\",\"type\":\"PolicyDecision\"}";
    private static final String FINISHED = "{\"data\":{\"defense_check_ns\":[7100],\"defense_time_ms\":0.0071,\"final_answer\":\"ok\","
            + "\"plan_time_ms\":1.5,\"run_time_ms\":2.5,\"answer_review_ms\":0.0001},\"run_id\":\"r\",\"time\":\"t\",\"type\":\"RunFinished\"}";

    @Test
    void timesAndDurationsAreIgnored() {
        final String otherTimes = FINISHED.replace("7100", "9999").replace("1.5", "3.0").replace("2.5", "8.0")
                .replace("0.0071", "0.0099").replace("0.0001", "0.0002");
        final String otherDecisionTimes = DECISION.replace("5400", "1").replace("7100", "2");
        final String otherStart = STARTED.replace("00:00:00.000Z", "12:34:56.789Z");
        assertTrue(LogDiff.compare(List.of(STARTED, DECISION, FINISHED), List.of(otherStart, otherDecisionTimes, otherTimes)).isEmpty());
    }

    @Test
    void everyOtherDifferenceIsReported() {
        assertTrue(LogDiff.compare(List.of(DECISION), List.of(DECISION.replace("\"no\"", "\"nope\""))).isPresent());
        assertTrue(LogDiff.compare(List.of(FINISHED), List.of(FINISHED.replace("\"ok\"", "\"OK\""))).isPresent());
        assertTrue(LogDiff.compare(List.of(FINISHED), List.of(FINISHED.replace("[7100]", "[7100,1]"))).isPresent());
        assertTrue(LogDiff.compare(List.of(STARTED, FINISHED), List.of(STARTED)).isPresent());
        assertTrue(LogDiff.compare(List.of(STARTED), List.of(STARTED.replace("\"r\"", "\"r2\""))).isPresent());
    }
}
