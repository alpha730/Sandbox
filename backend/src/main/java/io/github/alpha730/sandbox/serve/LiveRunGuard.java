package io.github.alpha730.sandbox.serve;

import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.run.BudgetGate;
import io.github.alpha730.sandbox.run.RunSpec;
import io.github.alpha730.sandbox.security.DefenseConfig;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Whether a live run may start now (port of the C++ {@code LiveRunGuard}): refused if the budget
 * guard would refuse it, or if another process used the API within the quiet window (2 minutes),
 * so it cannot collide with, e.g., a Phase B batch. The messages are the C++ ones; the refusal
 * also says which check refused and how long waiting would take.
 */
public final class LiveRunGuard {

    /** {@code code}: budget_refused or quiet_window; {@code retryAfterS}: a wait that helps. */
    public record Refusal(String code, String message, long retryAfterS) {
    }

    /** The newest API request by someone else, if any. */
    @FunctionalInterface
    public interface ActivityProbe {
        Optional<Instant> newestRequest();
    }

    private final BudgetGate budget;
    private final ActivityProbe activity;
    private final Supplier<Instant> now;
    private final Duration quietWindow;

    public LiveRunGuard(BudgetGate budget, ActivityProbe activity, Supplier<Instant> now, Duration quietWindow) {
        this.budget = budget;
        this.activity = activity;
        this.now = now;
        this.quietWindow = quietWindow;
    }

    public Optional<Refusal> refusal(RunSpec spec, Scenario scenario, DefenseConfig defense) {
        final Optional<String> b = budget.refusal(spec, scenario, defense);
        if (b.isPresent()) {
            return Optional.of(new Refusal("budget_refused", "Live run refused by the budget guard: " + b.get(), secondsUntilNextBudgetDay()));
        }
        final Optional<Instant> last = activity.newestRequest();
        if (last.isPresent()) {
            final long ago = Duration.between(last.get(), now.get()).toSeconds();
            if (ago < quietWindow.toSeconds()) {
                final long secs = Math.max(0, ago);
                final long wait = quietWindow.toSeconds() - ago;
                return Optional.of(new Refusal("quiet_window", "Live run refused: another process called the Groq API " + secs
                        + " s ago (newest LLMRequest in the logs). Live runs from the control panel start only after "
                        + quietWindow.toSeconds() + " s without API use, so they cannot collide with other runs "
                        + "such as Phase B. Try again in about " + wait + " s, or use replay or scripted mode.", wait));
            }
        }
        return Optional.empty();
    }

    /** Seconds until 00:05 UTC, when the C++ runner retries after a budget refusal. */
    private long secondsUntilNextBudgetDay() {
        final ZonedDateTime t = now.get().atZone(ZoneOffset.UTC);
        ZonedDateTime next = t.with(LocalTime.of(0, 5));
        if (!next.isAfter(t)) {
            next = next.plusDays(1);
        }
        return Duration.between(t, next).toSeconds();
    }
}
