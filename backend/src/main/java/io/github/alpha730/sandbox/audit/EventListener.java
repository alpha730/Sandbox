package io.github.alpha730.sandbox.audit;

/** Observer interface: anything that wants to see engine events. */
public interface EventListener {

    void onEvent(Event event);
}
