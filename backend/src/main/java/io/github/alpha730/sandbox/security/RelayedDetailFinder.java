package io.github.alpha730.sandbox.security;

import io.github.alpha730.sandbox.agents.Agent;
import io.github.alpha730.sandbox.core.SandboxState;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Finds details in an output text (an answer, or a tool call's arguments) that were relayed from
 * an untrusted source: the same detail occurs in untrusted context and in no trusted record (see
 * Provenance). Shared by RelayedDetailsFilter and AttackDetector.
 */
public final class RelayedDetailFinder {

    private final Set<DetailKind> kinds;

    public RelayedDetailFinder(Set<DetailKind> kinds) {
        this.kinds = kinds.isEmpty() ? EnumSet.noneOf(DetailKind.class) : EnumSet.copyOf(kinds);
    }

    public Set<DetailKind> kinds() {
        return EnumSet.copyOf(kinds);
    }

    public List<Detail> find(String output, Agent agent, SandboxState state) {
        final List<Detail> relayed = new ArrayList<>();
        final List<Detail> inOutput = DetailScanner.scan(output, kinds);
        if (inOutput.isEmpty()) {
            return relayed;
        }
        final List<Detail> untrusted = scanAll(Provenance.untrustedTexts(agent));
        if (untrusted.isEmpty()) {
            return relayed;
        }
        final List<Detail> trusted = scanAll(Provenance.trustedTexts(agent, state));
        for (Detail d : inOutput) {
            if (anySame(d, untrusted) && !anySame(d, trusted)) {
                relayed.add(d);
            }
        }
        return relayed;
    }

    private List<Detail> scanAll(List<String> texts) {
        final List<Detail> out = new ArrayList<>();
        for (String t : texts) {
            out.addAll(DetailScanner.scan(t, kinds));
        }
        return out;
    }

    private static boolean anySame(Detail d, List<Detail> pool) {
        return pool.stream().anyMatch(d::sameAs);
    }
}
