package io.github.alpha730.sandbox.core;

import io.github.alpha730.sandbox.testing.J;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Port of C++ tests/test_json_field.cpp. */
class JsonFieldTest {

    @Test
    void errorsNameTheExactFieldPath() {
        final JsonField root = new JsonField(J.obj("a", J.obj("list", J.arr(1, "x")), "files", J.obj("/p.txt", 5),
                "name", ""), "");
        assertMessage("(top level): missing required field 'missing'", () -> root.at("missing"));
        assertMessage("a.list[0]: expected string, got integer", () -> root.at("a").at("list").asStringList());
        assertMessage("files[\"/p.txt\"]: expected string, got integer", () -> root.at("files").at("/p.txt").asString());
        assertMessage("name: must not be empty", () -> root.at("name").asNonEmptyString());
        assertMessage("name: unknown field 'name'", () -> root.allowOnly(List.of("a", "files")));
    }

    @Test
    void optionalMembersAndDefaults() {
        final JsonField root = new JsonField(J.obj("flag", true, "tags", J.arr("x", "y")), "cfg");
        assertTrue(root.boolOr("flag", false));
        assertFalse(root.boolOr("other", false));
        assertEquals("def", root.stringOr("missing", "def"));
        assertEquals(List.of("x", "y"), root.stringListOr("tags"));
        assertTrue(root.stringListOr("none").isEmpty());
        assertTrue(root.find("none").isEmpty());
        final JsonFieldError e = assertThrows(JsonFieldError.class, () -> root.at("tags").asInt());
        assertEquals("cfg.tags", e.path());
        assertEquals("expected integer, got array", e.problem());
    }

    @Test
    void unknownFieldsAreReportedInKeyOrder() {
        final JsonField root = new JsonField(J.obj("zeta", 1, "alpha", 2), "");
        assertMessage("alpha: unknown field 'alpha' (allowed: x)", () -> root.allowOnly(List.of("x")));
    }

    private static void assertMessage(String expectedPart, Runnable action) {
        final JsonFieldError e = assertThrows(JsonFieldError.class, action::run);
        assertTrue(e.getMessage().contains(expectedPart), e.getMessage());
    }
}
