package io.github.alpha730.sandbox.gateway;

import io.github.alpha730.sandbox.audit.EventListener;
import io.github.alpha730.sandbox.run.ReplayCatalog;
import io.github.alpha730.sandbox.serve.RunSignals;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * What the control panel adds to a gateway run that carries out one of its jobs: listeners on the
 * run's events (the page's live timeline), the delay before each step and the Stop signal
 * (ControlledStrategy), the recording the panel chose for a replay, and what to do when the run
 * has ended (after its log is closed and the run slot released).
 */
public record PanelAttachment(List<EventListener> listeners, RunSignals signals, Duration stepDelay,
                              Optional<ReplayCatalog.Recorded> recording, Consumer<GatewayRun> onFinished) {

    public PanelAttachment {
        listeners = List.copyOf(listeners);
    }
}
