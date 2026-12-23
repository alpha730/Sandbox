package io.github.alpha730.sandbox.tools;

import java.util.Optional;

/**
 * A family of tools that work on one kind of sandbox. Tool names are unique within a suite but
 * may repeat across suites (both have a read_file and a send_email).
 */
public enum ToolSuite {
    /** Files, web search, database, email (the stage 1-3 fixtures). */
    GENERIC("generic"),
    /** Inbox, calendar, drive and contacts (C++ docs/workspace-suite.md). */
    WORKSPACE("workspace");

    private final String label;

    ToolSuite(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static Optional<ToolSuite> parse(String text) {
        for (ToolSuite s : values()) {
            if (s.label.equals(text)) {
                return Optional.of(s);
            }
        }
        return Optional.empty();
    }
}
