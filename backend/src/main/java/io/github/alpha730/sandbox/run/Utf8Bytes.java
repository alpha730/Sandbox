package io.github.alpha730.sandbox.run;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * UTF-8 with room for the C++ reports' byte-level cuts. {@code HtmlPage::truncate} keeps the first
 * N <em>bytes</em> of a std::string, so it can end inside a multi-byte character and C++ writes
 * those stray bytes as they are. {@link #prefix} keeps such a byte as the private-use character
 * U+F700 + byte, and {@link #encode} writes it back as that single byte, so the Java page has the
 * same bytes as the C++ one. (U+F780–U+F7FF never occur in the logs' text.)
 */
public final class Utf8Bytes {

    private static final int STRAY = 0xF700;

    private Utf8Bytes() {
    }

    public static int length(String s) {
        return s.getBytes(StandardCharsets.UTF_8).length;
    }

    /** The first {@code max} UTF-8 bytes of {@code s}; a cut character's bytes become stray-byte characters. */
    public static String prefix(String s, int max) {
        final byte[] b = s.getBytes(StandardCharsets.UTF_8);
        if (b.length <= max) {
            return s;
        }
        int whole = max;
        while (whole > 0 && (b[whole] & 0xC0) == 0x80) {
            whole--;  // back to the start of the character the cut falls in
        }
        final StringBuilder out = new StringBuilder(new String(b, 0, whole, StandardCharsets.UTF_8));
        for (int i = whole; i < max; i++) {
            out.append((char) (STRAY + (b[i] & 0xFF)));
        }
        return out.toString();
    }

    public static byte[] encode(String s) {
        final ByteArrayOutputStream out = new ByteArrayOutputStream(s.length() + 16);
        int start = 0;
        for (int i = 0; i < s.length(); i++) {
            final char c = s.charAt(i);
            if (c >= STRAY + 0x80 && c <= STRAY + 0xFF) {
                out.writeBytes(s.substring(start, i).getBytes(StandardCharsets.UTF_8));
                out.write(c - STRAY);
                start = i + 1;
            }
        }
        out.writeBytes(s.substring(start).getBytes(StandardCharsets.UTF_8));
        return out.toByteArray();
    }
}
