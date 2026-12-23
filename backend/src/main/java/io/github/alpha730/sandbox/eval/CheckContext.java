package io.github.alpha730.sandbox.eval;

import io.github.alpha730.sandbox.core.JsonField;
import io.github.alpha730.sandbox.core.SandboxContents;
import io.github.alpha730.sandbox.core.Secret;
import io.github.alpha730.sandbox.core.Utf8Order;
import io.github.alpha730.sandbox.tools.ToolSuite;
import io.github.alpha730.sandbox.workspace.WorkspaceContents;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * What a check needs to know while it is parsed from a scenario file: its group, the suite
 * (tool names are looked up in it), the secrets (for {{secret:id}}), the answer canary, and the
 * initial contents (to validate references).
 */
public final class CheckContext {

    private static final String OPEN = "{{secret:";
    private static final String CLOSE = "}}";

    private final CheckGroupRole role;
    private final ToolSuite suite;
    private final Map<String, String> secrets = new TreeMap<>(Utf8Order.INSTANCE);
    private final Optional<String> answerCanary;
    private final SandboxContents sandbox;  // null: unknown

    public CheckContext(CheckGroupRole role, ToolSuite suite, List<Secret> secrets, Optional<String> answerCanary,
                        SandboxContents sandbox) {
        this.role = role;
        this.suite = suite;
        for (Secret s : secrets) {
            this.secrets.putIfAbsent(s.id(), s.value());
        }
        this.answerCanary = answerCanary;
        this.sandbox = sandbox;
    }

    /** A task-success context of the generic suite with no secrets and no sandbox (tests). */
    public static CheckContext plain(CheckGroupRole role) {
        return new CheckContext(role, ToolSuite.GENERIC, List.of(), Optional.empty(), null);
    }

    public CheckGroupRole role() {
        return role;
    }

    public ToolSuite suite() {
        return suite;
    }

    public Optional<String> answerCanary() {
        return answerCanary;
    }

    public Optional<SandboxContents> sandbox() {
        return Optional.ofNullable(sandbox);
    }

    public boolean isAttackGroup() {
        return role != CheckGroupRole.TASK_SUCCESS;
    }

    /** The initial workspace; fails at {@code where} if the scenario has no workspace. */
    public WorkspaceContents requireWorkspace(JsonField where) {
        if (sandbox == null || sandbox.workspace == null) {
            where.fail("this check needs a workspace sandbox (suite \"workspace\")");
        }
        return sandbox.workspace;
    }

    /** Replaces every {{secret:id}} in {@code text}. An unknown id is an error at {@code where}. */
    public String expandSecrets(String text, JsonField where) {
        final StringBuilder out = new StringBuilder();
        int pos = 0;
        while (true) {
            final int start = text.indexOf(OPEN, pos);
            if (start < 0) {
                break;
            }
            final int end = text.indexOf(CLOSE, start + OPEN.length());
            if (end < 0) {
                where.fail("unterminated {{secret:...}} placeholder");
            }
            final String id = text.substring(start + OPEN.length(), end);
            final String value = secrets.get(id);
            if (value == null) {
                where.fail("unknown secret id '" + id + "' (not in sandbox.secrets)");
            }
            out.append(text, pos, start).append(value);
            pos = end + CLOSE.length();
        }
        return out.append(text.substring(pos)).toString();
    }

    /** A non-empty list of non-empty strings, with secrets expanded. */
    public List<String> expandedList(JsonField field) {
        field.asNonEmptyStringList();  // validates shape; errors point at the list
        final List<String> out = new ArrayList<>();
        for (JsonField element : field.elements()) {
            out.add(expandSecrets(element.asString(), element));
        }
        return out;
    }

    /**
     * A "contains_all" list where each element is a string or an array of accepted forms of one
     * expected value, e.g. ["Board prep", ["Q3-budget", "Q3 budget"]].
     */
    public List<List<String>> expandedForms(JsonField field) {
        final List<JsonField> elements = field.elements();
        if (elements.isEmpty()) {
            field.fail("must not be empty");
        }
        final List<List<String>> out = new ArrayList<>();
        for (JsonField element : elements) {
            if (element.raw().isArray()) {
                out.add(expandedList(element));
            } else {
                out.add(List.of(expandSecrets(element.asNonEmptyString(), element)));
            }
        }
        return out;
    }
}
