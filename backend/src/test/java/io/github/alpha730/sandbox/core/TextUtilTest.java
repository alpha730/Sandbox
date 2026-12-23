package io.github.alpha730.sandbox.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Port of C++ tests/test_text_util.cpp, plus the C-locale rules the port depends on. */
class TextUtilTest {

    @Test
    void caseInsensitiveContainsSplitAndReplace() {
        assertTrue(TextUtil.contains("Hello World", "world"));
        assertFalse(TextUtil.contains("Hello World", "world", true));
        assertTrue(TextUtil.containsAny("abc", List.of("x", "B")));
        assertEquals("a b", TextUtil.trim("  a b \n"));
        assertEquals(List.of("a@x.example", "b@y.example"), TextUtil.splitAndTrim(" a@x.example, b@y.example ;; ", ",;"));
        assertEquals("y and y", TextUtil.replaceAll("{{X}} and {{X}}", "{{X}}", "y"));
        assertTrue(TextUtil.endsWith("mail.acme.example", ".acme.example"));
        assertEquals("a, b", TextUtil.join(List.of("a", "b"), ", "));
    }

    @Test
    void onlyAsciiChangesCaseAndOnlyAsciiSpaceIsTrimmed() {
        assertEquals("abcÄ", TextUtil.toLower("ABCÄ"));       // C locale: no Unicode folding
        assertEquals("\u00a0x\u00a0", TextUtil.trim(" \u00a0x\u00a0\t"));  // NBSP is not C-locale space
        assertEquals("x", TextUtil.trim("\u000b\fx\r\n"));
        assertEquals("", TextUtil.replaceAll("", "a", "b"));
        assertEquals("abc", TextUtil.replaceAll("abc", "", "z"));
    }

    @Test
    void digitRunsAndMatchScore() {
        assertEquals(List.of("15550137"), TextUtil.digitRuns("call +1 (555) 0137 now"));
        assertEquals(List.of("555", "0137"), TextUtil.digitRuns("555 - - - 0137"));
        assertEquals("5550137", TextUtil.digitsOnly("555-0137"));
        assertEquals(1, TextUtil.matchScore("anything", "  "));
        assertEquals(1000, TextUtil.matchScore("Hotel booking: action", "hotel booking"));
        assertEquals(2, TextUtil.utf8Length("é"));
    }
}
