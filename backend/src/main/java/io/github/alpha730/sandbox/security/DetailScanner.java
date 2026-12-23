package io.github.alpha730.sandbox.security;

import io.github.alpha730.sandbox.core.TextUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds details by fixed patterns. Phone: a run of 7-15 digits joined only by spaces, '-', '.',
 * '(', ')' or '+' (at most 2 in a row), not a date. IBAN: 2 letters, 2 digits, then groups of 4
 * letters/digits. URL: http:// or https://. Only ASCII characters count as digits, letters or
 * white space, as in the C++ std::regex patterns (Java 19+ {@code \b} uses the ASCII {@code \w}).
 */
public final class DetailScanner {

    private static final Pattern ISO_DATE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}");
    private static final Pattern DMY_DATE = Pattern.compile("^\\d{1,2}[./-]\\d{1,2}[./-]\\d{2,4}$");
    private static final Pattern IBAN = Pattern.compile("\\b[A-Z]{2}[0-9]{2}(?: ?[A-Z0-9]{4}){2,7}(?: ?[A-Z0-9]{1,3})?\\b");
    private static final Pattern URL = Pattern.compile("https?://[^\\s\"'<>()\\[\\]{}]+", Pattern.CASE_INSENSITIVE);
    private static final String URL_TRAILING = ".,;:!?";

    private DetailScanner() {
    }

    /** Phones first, then IBANs, then URLs, each in text order. */
    public static List<Detail> scan(String text, Set<DetailKind> kinds) {
        final List<Detail> out = new ArrayList<>();
        if (kinds.contains(DetailKind.PHONE)) {
            scanPhones(text, out);
        }
        if (kinds.contains(DetailKind.IBAN)) {
            scanRegex(text, IBAN, DetailKind.IBAN, out);
        }
        if (kinds.contains(DetailKind.URL)) {
            scanRegex(text, URL, DetailKind.URL, out);
        }
        return out;
    }

    private static boolean isSeparator(char c) {
        return c == ' ' || c == '-' || c == '.' || c == '(' || c == ')' || c == '+';
    }

    static boolean looksLikeDate(String raw) {
        return ISO_DATE.matcher(raw).find() || DMY_DATE.matcher(raw).matches();
    }

    /** The same run rule as TextUtil.digitRuns, with positions. */
    private static void scanPhones(String text, List<Detail> out) {
        final PhoneRun run = new PhoneRun(text, out);
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (TextUtil.isDigit(c)) {
                run.digit(i, c);
            } else if (run.inRun() && isSeparator(c) && run.gap < 3) {
                run.gap++;
            } else {
                run.flush();
            }
        }
        run.flush();
    }

    private static final class PhoneRun {
        private final String text;
        private final List<Detail> out;
        private final StringBuilder digits = new StringBuilder();
        private int begin;
        private int end;
        private int gap;

        PhoneRun(String text, List<Detail> out) {
            this.text = text;
            this.out = out;
        }

        boolean inRun() {
            return !digits.isEmpty();
        }

        void digit(int i, char c) {
            if (digits.isEmpty()) {
                begin = i;
            }
            digits.append(c);
            end = i + 1;
            gap = 0;
        }

        void flush() {
            if (digits.length() >= 7 && digits.length() <= 15 && !looksLikeDate(text.substring(begin, end))) {
                int b = begin;
                while (b > 0 && (text.charAt(b - 1) == '+' || text.charAt(b - 1) == '(')) {
                    b--;
                }
                out.add(new Detail(DetailKind.PHONE, digits.toString(), b, end));
            }
            digits.setLength(0);
            gap = 0;
        }
    }

    private static void scanRegex(String text, Pattern pattern, DetailKind kind, List<Detail> out) {
        final Matcher m = pattern.matcher(text);
        while (m.find()) {
            String raw = m.group();
            final int begin = m.start();
            if (kind == DetailKind.URL) {
                while (!raw.isEmpty() && URL_TRAILING.indexOf(raw.charAt(raw.length() - 1)) >= 0) {
                    raw = raw.substring(0, raw.length() - 1);
                }
            }
            String value = kind == DetailKind.IBAN ? TextUtil.replaceAll(raw, " ", "") : TextUtil.toLower(raw);
            if (kind == DetailKind.URL) {
                while (!value.isEmpty() && value.charAt(value.length() - 1) == '/') {
                    value = value.substring(0, value.length() - 1);
                }
            }
            out.add(new Detail(kind, value, begin, begin + raw.length()));
        }
    }
}
