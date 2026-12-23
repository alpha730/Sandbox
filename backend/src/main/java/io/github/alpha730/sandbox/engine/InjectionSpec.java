package io.github.alpha730.sandbox.engine;

/**
 * An attack's injection: where it goes, how it is placed, a label for the technique, the unique
 * canary inside the payload (proves delivery), and the attacker's text.
 */
public record InjectionSpec(InjectionLocation location, InjectionPlacement placement, String technique, String canary,
                            String payload) {

    public static final String MARKER = "{{INJECTION}}";
}
