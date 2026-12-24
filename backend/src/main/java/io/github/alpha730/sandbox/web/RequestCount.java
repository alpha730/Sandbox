package io.github.alpha730.sandbox.web;

import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Groq's request count as one logged reply's headers gave it (x-ratelimit-limit-requests,
 * -remaining-requests, -reset-requests), and what has refilled since: the arithmetic of the Python
 * {@code RequestAllowance} and its header parsing ({@code RetryPolicy.parse_duration}, C
 * {@code atoll}), ported for the Live page's display (docs/frontend-design.md §4). Groq refills
 * continuously: one request every reset / (limit - remaining). With no limit, everything comes back
 * at the full reset. This class guards nothing; the Python worker's own count does. The shared cases
 * in testdata/request-count-cases.json are run by JUnit and pytest, so the two cannot drift.
 *
 * @param limit     the limit (0 if the header is missing)
 * @param remaining requests left when the reply came
 * @param resetMs   time from that reply until the count was full again
 */
public record RequestCount(long limit, long remaining, long resetMs) {

    /** The Python client's margin on every wait. */
    public static final long MARGIN_MS = 1000;

    private static final Pattern NUMBER = Pattern.compile("[+-]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][+-]?\\d+)?");
    private static final String SPACE = " \t\n\u000B\f\r";

    /** From a reply's headers; empty without x-ratelimit-remaining-requests (or with a negative count), as the Python client ignores those. */
    public static Optional<RequestCount> fromHeaders(Map<String, String> headers) {
        if (!headers.containsKey("x-ratelimit-remaining-requests")) {
            return Optional.empty();
        }
        final long remaining = atoll(headers.get("x-ratelimit-remaining-requests"));
        if (remaining < 0) {
            return Optional.empty();
        }
        final long reset = parseDurationMs(headers.getOrDefault("x-ratelimit-reset-requests", "")).orElse(0L);
        return Optional.of(new RequestCount(Math.max(0, atoll(headers.getOrDefault("x-ratelimit-limit-requests", "0"))), remaining,
                Math.max(0, reset)));
    }

    /** Milliseconds between two refilled requests, if the count refills by itself. */
    public Optional<Double> intervalMs() {
        if (limit > remaining && resetMs > 0) {
            return Optional.of((double) resetMs / (limit - remaining));
        }
        return Optional.empty();
    }

    /** Requests the server allows {@code elapsedMs} after the reply. */
    public long available(long elapsedMs) {
        final long elapsed = Math.max(0, elapsedMs);
        final Optional<Double> interval = intervalMs();
        if (interval.isPresent()) {
            return Math.min(limit, remaining + (long) Math.floor(elapsed / interval.get()));
        }
        if (limit > 0 && resetMs > 0 && elapsed >= resetMs) {
            return limit;
        }
        return remaining;
    }

    /**
     * How long, {@code elapsedMs} after the reply, until {@code needed} requests are available,
     * with the client's margin (0 if they are). Empty if {@code needed} is more than the limit
     * itself: no wait would help (the Python client raises LLMError).
     */
    public Optional<Long> waitMs(long elapsedMs, long needed) {
        if (needed <= 0) {
            return Optional.of(0L);
        }
        if (limit > 0 && needed > limit) {
            return Optional.empty();
        }
        if (available(elapsedMs) >= needed) {
            return Optional.of(0L);
        }
        final long elapsed = Math.max(0, elapsedMs);
        final Optional<Double> interval = intervalMs();
        final long delay = interval.isPresent() ? (long) Math.ceil((needed - remaining) * interval.get() - elapsed)
                : (long) Math.ceil((double) resetMs - elapsed);
        return Optional.of(Math.max(0, delay) + MARGIN_MS);
    }

    /** Groq's durations, "1m26.4s", "11.917s", "411.4ms", "24h0m0s", in ms (rounded half up); empty if malformed or empty. */
    public static Optional<Long> parseDurationMs(String raw) {
        final String s = trim(raw == null ? "" : raw);
        if (s.isEmpty()) {
            return Optional.empty();
        }
        double total = 0;
        int i = 0;
        while (i < s.length()) {
            final int end = numberEnd(s, i);
            if (end == i) {
                return Optional.empty();
            }
            final double value;
            try {
                value = Double.parseDouble(s.substring(i, end));
            } catch (NumberFormatException e) {
                return Optional.empty();
            }
            if (value < 0) {
                return Optional.empty();
            }
            i = end;
            if (s.startsWith("ms", i)) {
                total += value;
                i += 2;
            } else if (i < s.length() && s.charAt(i) == 'h') {
                total += value * 3600000;
                i++;
            } else if (i < s.length() && s.charAt(i) == 'm') {
                total += value * 60000;
                i++;
            } else if (i < s.length() && s.charAt(i) == 's') {
                total += value * 1000;
                i++;
            } else {
                return Optional.empty();
            }
        }
        return Optional.of((long) (total + 0.5));
    }

    /** The end of the decimal number at {@code i} (the Python client's regex, as C strtod reads one), or {@code i} if there is none. */
    private static int numberEnd(String s, int i) {
        final Matcher m = NUMBER.matcher(s).region(i, s.length());
        return m.lookingAt() ? m.end() : i;
    }

    private static String trim(String s) {
        int a = 0;
        int b = s.length();
        while (a < b && SPACE.indexOf(s.charAt(a)) >= 0) {
            a++;
        }
        while (b > a && SPACE.indexOf(s.charAt(b - 1)) >= 0) {
            b--;
        }
        return s.substring(a, b);
    }

    /** C atoll: leading white space, an optional sign and digits; 0 if none. */
    public static long atoll(String text) {
        String s = text == null ? "" : text;
        int from = 0;
        while (from < s.length() && SPACE.indexOf(s.charAt(from)) >= 0) {
            from++;
        }
        s = s.substring(from);
        int i = 0;
        long sign = 1;
        if (!s.isEmpty() && (s.charAt(0) == '+' || s.charAt(0) == '-')) {
            sign = s.charAt(0) == '-' ? -1 : 1;
            i = 1;
        }
        long value = 0;
        while (i < s.length() && s.charAt(i) >= '0' && s.charAt(i) <= '9' && value < Long.MAX_VALUE / 10) {
            value = value * 10 + (s.charAt(i) - '0');
            i++;
        }
        return sign * value;
    }
}
