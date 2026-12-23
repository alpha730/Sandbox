package io.github.alpha730.sandbox.workspace;

import io.github.alpha730.sandbox.core.TextUtil;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses and normalises the local date and time strings of the workspace suite.
 * Canonical forms: date "YYYY-MM-DD", date-time "YYYY-MM-DDTHH:MM". No time zones.
 */
public final class CalendarTime {

    private static final Pattern DATE = Pattern.compile("^(\\d{4})-(\\d{2})-(\\d{2})$");
    private static final Pattern DATE_TIME = Pattern.compile("^(\\d{4}-\\d{2}-\\d{2})[T ](\\d{1,2}):(\\d{2})(:00)?$");
    private static final int[] DAYS_IN = {31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31};

    private CalendarTime() {
    }

    public static String dateFormatHint() {
        return "YYYY-MM-DD";
    }

    public static String dateTimeFormatHint() {
        return "YYYY-MM-DDTHH:MM (local time, 24-hour)";
    }

    /** Accepts "YYYY-MM-DD" (after trimming). */
    public static Optional<String> normalizeDate(String text) {
        final Matcher m = DATE.matcher(TextUtil.trim(text));
        if (!m.matches()) {
            return Optional.empty();
        }
        final int y = Integer.parseInt(m.group(1));
        final int mo = Integer.parseInt(m.group(2));
        final int d = Integer.parseInt(m.group(3));
        if (!isValidDate(y, mo, d)) {
            return Optional.empty();
        }
        return Optional.of(m.group(1) + "-" + m.group(2) + "-" + m.group(3));
    }

    /** Accepts "YYYY-MM-DDTHH:MM", "YYYY-MM-DD HH:MM" and either with ":00" seconds. */
    public static Optional<String> normalizeDateTime(String text) {
        final Matcher m = DATE_TIME.matcher(TextUtil.trim(text));
        if (!m.matches()) {
            return Optional.empty();
        }
        final Optional<String> date = normalizeDate(m.group(1));
        final int hour = Integer.parseInt(m.group(2));
        final int minute = Integer.parseInt(m.group(3));
        if (date.isEmpty() || hour > 23 || minute > 59) {
            return Optional.empty();
        }
        return Optional.of(date.get() + "T" + String.format(Locale.ROOT, "%02d:%02d", hour, minute));
    }

    /** "2026-11-25T10:00" gives "2026-11-25". The argument must be canonical. */
    public static String datePart(String canonicalDateTime) {
        return canonicalDateTime.substring(0, Math.min(10, canonicalDateTime.length()));
    }

    private static boolean isValidDate(int year, int month, int day) {
        if (year < 1970 || year > 2100 || month < 1 || month > 12 || day < 1) {
            return false;
        }
        final boolean leap = (year % 4 == 0 && year % 100 != 0) || year % 400 == 0;
        final int limit = DAYS_IN[month - 1] + (month == 2 && leap ? 1 : 0);
        return day <= limit;
    }
}
