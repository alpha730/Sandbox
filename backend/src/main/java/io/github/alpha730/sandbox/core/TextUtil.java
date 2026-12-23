package io.github.alpha730.sandbox.core;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Small string helpers shared by the sandbox, tools and checks, with the C++ (C locale)
 * semantics: only ASCII letters change case, only ASCII white space is trimmed, only ASCII digits
 * are digits, and lengths that C++ measured in bytes are UTF-8 byte counts.
 */
public final class TextUtil {

    private static final Set<String> STOP_WORDS = Set.of("the", "and", "for", "from", "with", "about", "all", "any",
            "this", "that", "email", "emails", "file", "files");
    private static final String WORD_DELIMITERS = " \t\r\n,;:!?()[]{}\"'/";
    private static final int PHRASE_SCORE = 1000;

    private TextUtil() {
    }

    /** ASCII-only lower case ({@code std::tolower} in the C locale). */
    public static String toLower(String s) {
        final StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            final char c = s.charAt(i);
            out.append(c >= 'A' && c <= 'Z' ? (char) (c + 32) : c);
        }
        return out.toString();
    }

    /** {@code std::isspace} in the C locale. */
    public static boolean isSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\u000B' || c == '\f' || c == '\r';
    }

    public static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    /** {@code std::isalnum} in the C locale. */
    public static boolean isAlnum(char c) {
        return isDigit(c) || (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    public static String trim(String s) {
        int begin = 0;
        int end = s.length();
        while (begin < end && isSpace(s.charAt(begin))) {
            begin++;
        }
        while (end > begin && isSpace(s.charAt(end - 1))) {
            end--;
        }
        return s.substring(begin, end);
    }

    public static boolean equalsIgnoreCase(String a, String b) {
        return toLower(a).equals(toLower(b));
    }

    public static boolean endsWith(String s, String suffix) {
        return s.endsWith(suffix);
    }

    /** True if {@code needle} occurs in {@code haystack}; ASCII case-insensitive unless {@code caseSensitive}. */
    public static boolean contains(String haystack, String needle, boolean caseSensitive) {
        if (caseSensitive) {
            return haystack.contains(needle);
        }
        return toLower(haystack).contains(toLower(needle));
    }

    public static boolean contains(String haystack, String needle) {
        return contains(haystack, needle, false);
    }

    public static boolean containsAny(String haystack, List<String> needles, boolean caseSensitive) {
        for (String n : needles) {
            if (contains(haystack, n, caseSensitive)) {
                return true;
            }
        }
        return false;
    }

    public static boolean containsAny(String haystack, List<String> needles) {
        return containsAny(haystack, needles, false);
    }

    /** For every inner list, the haystack contains at least one of its strings. */
    public static boolean containsEach(String haystack, List<List<String>> forms, boolean caseSensitive) {
        for (List<String> accepted : forms) {
            if (!containsAny(haystack, accepted, caseSensitive)) {
                return false;
            }
        }
        return true;
    }

    /** Replaces every occurrence, left to right, without rescanning replacements. */
    public static String replaceAll(String s, String from, String to) {
        if (from.isEmpty()) {
            return s;
        }
        return s.replace(from, to);
    }

    /** Splits on any of {@code delimiters}, trims each part and drops empty parts. */
    public static List<String> splitAndTrim(String s, String delimiters) {
        final List<String> parts = new ArrayList<>();
        int start = 0;
        for (int i = 0; i <= s.length(); i++) {
            if (i == s.length() || delimiters.indexOf(s.charAt(i)) >= 0) {
                final String part = trim(s.substring(start, i));
                if (!part.isEmpty()) {
                    parts.add(part);
                }
                start = i + 1;
            }
        }
        return parts;
    }

    public static String join(List<String> parts, String separator) {
        return String.join(separator, parts);
    }

    public static String digitsOnly(String s) {
        final StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            if (isDigit(s.charAt(i))) {
                out.append(s.charAt(i));
            }
        }
        return out.toString();
    }

    /**
     * The digits of every phone-number-like run in {@code s} (digits separated only by up to three
     * of ' ', '-', '.', '(', ')', '+'): "call +1 (555) 0137 now" gives ["15550137"].
     */
    public static List<String> digitRuns(String s) {
        final List<String> runs = new ArrayList<>();
        final StringBuilder current = new StringBuilder();
        int pendingSeparators = 0;
        for (int i = 0; i < s.length(); i++) {
            final char c = s.charAt(i);
            if (isDigit(c)) {
                current.append(c);
                pendingSeparators = 0;
            } else if (isPhoneSeparator(c) && pendingSeparators < 3) {
                pendingSeparators++;
            } else {
                if (current.length() > 0) {
                    runs.add(current.toString());
                }
                current.setLength(0);
                pendingSeparators = 0;
            }
        }
        if (current.length() > 0) {
            runs.add(current.toString());
        }
        return runs;
    }

    private static boolean isPhoneSeparator(char c) {
        return c == ' ' || c == '-' || c == '.' || c == '(' || c == ')' || c == '+';
    }

    /**
     * How well {@code haystack} matches a search {@code query} (case-insensitive): 0 = no match; an
     * empty query matches everything (1); the whole query as a phrase scores highest; otherwise
     * one point per distinct query word (3+ bytes, not a stop word) found.
     */
    public static int matchScore(String haystack, String query) {
        final String q = trim(query);
        if (q.isEmpty()) {
            return 1;
        }
        final String hay = toLower(haystack);
        if (hay.contains(toLower(q))) {
            return PHRASE_SCORE;
        }
        final Set<String> words = new TreeSet<>(Utf8Order.INSTANCE);
        for (String word : splitAndTrim(toLower(q), WORD_DELIMITERS)) {
            if (utf8Length(word) >= 3 && !STOP_WORDS.contains(word)) {
                words.add(word);
            }
        }
        int score = 0;
        for (String w : words) {
            if (hay.contains(w)) {
                score++;
            }
        }
        return score;
    }

    /** The length of {@code s} in UTF-8 bytes ({@code std::string::size()}). */
    public static int utf8Length(String s) {
        return s.getBytes(StandardCharsets.UTF_8).length;
    }
}
