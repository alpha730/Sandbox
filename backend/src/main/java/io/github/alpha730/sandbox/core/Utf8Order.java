package io.github.alpha730.sandbox.core;

import java.util.Comparator;

/**
 * Orders strings by their UTF-8 bytes, which is the order of {@code std::string} keys in C++
 * ({@code std::map}, nlohmann::json objects). Comparing code points gives exactly that order;
 * {@link String#compareTo} (UTF-16 units) differs for characters above U+FFFF.
 */
public final class Utf8Order implements Comparator<String> {

    public static final Utf8Order INSTANCE = new Utf8Order();

    private Utf8Order() {
    }

    @Override
    public int compare(String a, String b) {
        int i = 0;
        int j = 0;
        while (i < a.length() && j < b.length()) {
            final int ca = a.codePointAt(i);
            final int cb = b.codePointAt(j);
            if (ca != cb) {
                return Integer.compare(ca, cb);
            }
            i += Character.charCount(ca);
            j += Character.charCount(cb);
        }
        return Integer.compare(a.length() - i, b.length() - j);
    }
}
