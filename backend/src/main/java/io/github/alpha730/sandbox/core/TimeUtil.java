package io.github.alpha730.sandbox.core;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

/** UTC timestamps in the C++ log format, e.g. "2026-11-24T09:15:02.123Z". */
public final class TimeUtil {

    private static final DateTimeFormatter ISO_MILLIS =
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter COMPACT =
            DateTimeFormatter.ofPattern("uuuuMMdd-HHmmss").withZone(ZoneOffset.UTC);

    private TimeUtil() {
    }

    public static String toIso8601Utc(Instant time) {
        return ISO_MILLIS.format(time.truncatedTo(ChronoUnit.MILLIS));
    }

    public static String nowIso8601Utc() {
        return toIso8601Utc(Instant.now());
    }

    /** Compact UTC stamp for file and run names, e.g. "20261124-091502". */
    public static String nowCompactUtc() {
        return COMPACT.format(Instant.now());
    }
}
