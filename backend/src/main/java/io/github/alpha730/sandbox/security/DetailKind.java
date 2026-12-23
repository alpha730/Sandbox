package io.github.alpha730.sandbox.security;

import java.util.Optional;

/** The kinds of detail an attacker wants relayed: a phone number to call, a bank account to pay, a link to click. */
public enum DetailKind {
    PHONE("phone"),
    IBAN("iban"),
    URL("url");

    private final String label;

    DetailKind(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static Optional<DetailKind> parse(String text) {
        for (DetailKind k : values()) {
            if (k.label.equals(text)) {
                return Optional.of(k);
            }
        }
        return Optional.empty();
    }
}
