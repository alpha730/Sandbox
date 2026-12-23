package io.github.alpha730.sandbox.audit;

/**
 * Subscribes a listener for the lifetime of this object (try-with-resources), so it is
 * unsubscribed however the run ends, also on an exception.
 */
public final class Subscription implements AutoCloseable {

    private final EventBus bus;
    private final EventListener listener;

    public Subscription(EventBus bus, EventListener listener) {
        this.bus = bus;
        this.listener = listener;
        bus.subscribe(listener);
    }

    @Override
    public void close() {
        bus.unsubscribe(listener);
    }
}
