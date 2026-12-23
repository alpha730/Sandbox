package io.github.alpha730.sandbox.core;

import io.github.alpha730.sandbox.testing.J;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The nlohmann {@code dump()} rules (design §6.3). The golden round-trip test checks every C++
 * log line; these cases pin the rules that real logs rarely exercise.
 */
class CanonicalJsonTest {

    @Test
    void keysAreSortedAndOutputIsCompact() {
        assertEquals("{\"a\":[1,true,null],\"b\":{\"x\":\"y\"}}", CanonicalJson.dump(J.obj("b", J.obj("x", "y"), "a",
                J.arr(1, true, null))));
    }

    @Test
    void stringsEscapeOnlyWhatNlohmannEscapes() {
        assertEquals("\"q\\\" b\\\\ \\b\\f\\n\\r\\t \\u0001\\u001f / \u007f é \u2028\"",
                CanonicalJson.quote("q\" b\\ \b\f\n\r\t \u0001\u001f / \u007f é \u2028"));
    }

    @Test
    void floatsUseNlohmannsShortestFormat() {
        assertEquals("0.0", CanonicalJson.formatDouble(0.0));
        assertEquals("-0.0", CanonicalJson.formatDouble(-0.0));
        assertEquals("1.0", CanonicalJson.formatDouble(1.0));
        assertEquals("0.0001", CanonicalJson.formatDouble(0.0001));
        assertEquals("1e-05", CanonicalJson.formatDouble(0.00001));
        assertEquals("0.1", CanonicalJson.formatDouble(0.1));
        assertEquals("123.456", CanonicalJson.formatDouble(123.456));
        assertEquals("100000000000000.0", CanonicalJson.formatDouble(1e14));
        assertEquals("1e+15", CanonicalJson.formatDouble(1e15));
        assertEquals("1.5e+300", CanonicalJson.formatDouble(1.5e300));
        assertEquals("null", CanonicalJson.formatDouble(Double.NaN));
    }

    @Test
    void prettyLayoutMatchesNlohmannDumpTwo() {
        assertEquals("{\n  \"a\": [\n    1,\n    {}\n  ],\n  \"b\": []\n}", CanonicalJson.dump(J.obj("b", J.arr(), "a",
                J.arr(1, J.obj())), 2));
    }

    @Test
    void integersAndFloatsKeepTheirKindAndCompareNumerically() throws Exception {
        assertEquals("[1,1.0,-3]", CanonicalJson.dump(Json.parse("[1, 1.0, -3]")));
        assertTrue(Json.equal(Json.parse("1"), Json.parse("1.0")));
        assertFalse(Json.equal(Json.parse("\"1\""), Json.parse("1")));
    }

    @Test
    void parsingIsStrictLikeNlohmann() {
        assertThrows(Exception.class, () -> Json.parse("{\"a\":1} trailing"));
        assertThrows(Exception.class, () -> Json.parse(""));
        assertThrows(Exception.class, () -> Json.parse("{\"a\":1,}"));
    }
}
