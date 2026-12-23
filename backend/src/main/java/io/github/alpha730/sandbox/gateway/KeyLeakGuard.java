package io.github.alpha730.sandbox.gateway;

import java.util.regex.Pattern;

/**
 * The second net of design §5: Java never has the API key, so it refuses any posted event whose
 * text looks like one: "Bearer" followed by a token, or a Groq key ({@code gsk_} + 20 or more
 * letters and digits). The refused text is never echoed.
 */
public final class KeyLeakGuard {

    private static final Pattern BEARER = Pattern.compile("Bearer\\s+[A-Za-z0-9._~+/=-]{8,}");
    private static final Pattern GROQ_KEY = Pattern.compile("gsk_[A-Za-z0-9]{20,}");

    private KeyLeakGuard() {
    }

    /** Throws 400 forbidden_event if {@code canonicalText} holds key-like text. */
    public static void check(String what, String canonicalText) {
        if (BEARER.matcher(canonicalText).find() || GROQ_KEY.matcher(canonicalText).find()) {
            throw new GatewayError(400, "forbidden_event", what + " contains text that looks like an API key or an Authorization header; "
                    + "it was not written (strip the key before posting)");
        }
    }
}
