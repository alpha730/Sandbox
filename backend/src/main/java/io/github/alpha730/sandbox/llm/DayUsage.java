package io.github.alpha730.sandbox.llm;

/** Tokens and requests spent on one UTC day by one model (C++ {@code TokenLedger::DayUsage}). */
public record DayUsage(long tokens, long requests) {

    public static DayUsage none() {
        return new DayUsage(0, 0);
    }
}
