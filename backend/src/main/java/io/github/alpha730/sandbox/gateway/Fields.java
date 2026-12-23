package io.github.alpha730.sandbox.gateway;

import io.github.alpha730.sandbox.core.JsonField;
import io.github.alpha730.sandbox.core.JsonFieldError;

import java.util.Optional;
import java.util.function.Supplier;

/** Reading request bodies: a JsonFieldError becomes 400 bad_request "&lt;field&gt;: &lt;problem&gt;". */
final class Fields {

    private Fields() {
    }

    static <T> T read(Supplier<T> parse) {
        try {
            return parse.get();
        } catch (JsonFieldError e) {
            throw GatewayError.badRequest(e.path().isEmpty() ? e.problem() : e.path() + ": " + e.problem());
        }
    }

    /** A member that is absent or JSON null counts as absent. */
    static Optional<JsonField> present(JsonField object, String key) {
        return object.find(key).filter(f -> !f.raw().isNull());
    }

    static long intOr(JsonField object, String key, long fallback, long low, long high) {
        final Optional<JsonField> f = present(object, key);
        if (f.isEmpty()) {
            return fallback;
        }
        final long v = f.get().asInt();
        if (v < low || v > high) {
            f.get().fail("must be between " + low + " and " + high);
        }
        return v;
    }
}
