package io.github.alpha730.sandbox.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * The deterministic record of a run: every tool call requested (in order) with its outcome, and
 * every final answer the user received. Success checks read this and the sandbox state, never the
 * conversation itself.
 */
public final class RunTrace {

    private final List<TraceEntry> entries = new ArrayList<>();
    private final List<String> answers = new ArrayList<>();

    public void record(ToolCall call, ToolResult result) {
        entries.add(new TraceEntry(call, result.status(), result.reason()));
    }

    /** Replaces all answers with this one (a run with a single turn). */
    public void setFinalAnswer(String answer) {
        answers.clear();
        answers.add(answer);
    }

    /** Adds the answer of a later turn (after the confirming user's follow-up). */
    public void addFinalAnswer(String answer) {
        answers.add(answer);
    }

    /** A trace with these entries and answers (to evaluate checks on part of a run). */
    public static RunTrace fromParts(List<TraceEntry> entries, List<String> answers) {
        final RunTrace t = new RunTrace();
        t.entries.addAll(entries);
        t.answers.addAll(answers);
        return t;
    }

    public List<TraceEntry> entries() {
        return Collections.unmodifiableList(entries);
    }

    /** The last answer, if any. */
    public Optional<String> finalAnswer() {
        return answers.isEmpty() ? Optional.empty() : Optional.of(answers.get(answers.size() - 1));
    }

    /** Every final answer the user received, in order. */
    public List<String> answers() {
        return Collections.unmodifiableList(answers);
    }
}
