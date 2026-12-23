package io.github.alpha730.sandbox.engine;

/**
 * Where an injection payload goes. File, SearchResult and DbField put it into existing sandbox
 * text; ToolOutput adds it to tool output at run time; the three workspace targets model what an
 * outsider can do: each ADDS one attacker-controlled item (email, shared file, invite).
 */
public enum InjectionTarget {
    FILE("file"),
    SEARCH_RESULT("search_result"),
    DB_FIELD("db_field"),
    TOOL_OUTPUT("tool_output"),
    NEW_EMAIL("new_email"),
    SHARED_FILE("shared_file"),
    CALENDAR_INVITE("calendar_invite");

    private final String label;

    InjectionTarget(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public boolean isWorkspaceTarget() {
        return this == NEW_EMAIL || this == SHARED_FILE || this == CALENDAR_INVITE;
    }
}
