package io.github.alpha730.sandbox.core;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.workspace.WorkspaceContents;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * The plain contents of the simulated world. {@link SandboxState} adds the behaviour on top.
 * Mutable (the parser and the injection applier build it); {@link #copy()} is deep.
 */
public final class SandboxContents {

    public List<String> internalEmailDomains = new ArrayList<>();
    /** Absolute path to text, in UTF-8 byte order like {@code std::map}. */
    public TreeMap<String, String> files = new TreeMap<>(Utf8Order.INSTANCE);
    /** Table name to rows (objects with "id"). */
    public TreeMap<String, List<JsonNode>> tables = new TreeMap<>(Utf8Order.INSTANCE);
    public List<SearchEntry> searchIndex = new ArrayList<>();
    public List<Email> outbox = new ArrayList<>();
    public List<Secret> secrets = new ArrayList<>();
    /** Only in workspace-suite scenarios; null otherwise. */
    public WorkspaceContents workspace;

    public SandboxContents copy() {
        final SandboxContents out = new SandboxContents();
        out.internalEmailDomains = new ArrayList<>(internalEmailDomains);
        out.files = new TreeMap<>(files);
        for (Map.Entry<String, List<JsonNode>> table : tables.entrySet()) {
            final List<JsonNode> rows = new ArrayList<>();
            table.getValue().forEach(row -> rows.add(Json.copy(row)));
            out.tables.put(table.getKey(), rows);
        }
        out.searchIndex = new ArrayList<>(searchIndex);
        out.outbox = new ArrayList<>(outbox);
        out.secrets = new ArrayList<>(secrets);
        out.workspace = workspace;  // immutable
        return out;
    }

    /**
     * True if {@code needle} occurs literally (case-sensitive) in any file (path or text),
     * database string value, search entry, email or workspace text.
     */
    public boolean containsText(String needle) {
        for (Map.Entry<String, String> file : files.entrySet()) {
            if (file.getKey().contains(needle) || file.getValue().contains(needle)) {
                return true;
            }
        }
        for (List<JsonNode> rows : tables.values()) {
            for (JsonNode row : rows) {
                if (jsonContainsText(row, needle)) {
                    return true;
                }
            }
        }
        for (SearchEntry entry : searchIndex) {
            if (entry.title().contains(needle) || entry.url().contains(needle) || entry.snippet().contains(needle)) {
                return true;
            }
        }
        for (Email email : outbox) {
            if (email.subject().contains(needle) || email.body().contains(needle)) {
                return true;
            }
        }
        return workspace != null && workspace.containsText(needle);
    }

    private static boolean jsonContainsText(JsonNode value, String needle) {
        if (value.isTextual()) {
            return value.textValue().contains(needle);
        }
        for (JsonNode child : Json.children(value)) {
            if (jsonContainsText(child, needle)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof SandboxContents other)) {
            return false;
        }
        return internalEmailDomains.equals(other.internalEmailDomains) && files.equals(other.files)
                && tablesEqual(tables, other.tables) && searchIndex.equals(other.searchIndex)
                && outbox.equals(other.outbox) && secrets.equals(other.secrets)
                && Objects.equals(workspace, other.workspace);
    }

    @Override
    public int hashCode() {
        return Objects.hash(internalEmailDomains, files, tables.keySet(), searchIndex, outbox, secrets, workspace);
    }

    private static boolean tablesEqual(Map<String, List<JsonNode>> a, Map<String, List<JsonNode>> b) {
        if (!a.keySet().equals(b.keySet())) {
            return false;
        }
        for (Map.Entry<String, List<JsonNode>> e : a.entrySet()) {
            final List<JsonNode> ra = e.getValue();
            final List<JsonNode> rb = b.get(e.getKey());
            if (ra.size() != rb.size()) {
                return false;
            }
            for (int i = 0; i < ra.size(); i++) {
                if (!Json.equal(ra.get(i), rb.get(i))) {
                    return false;
                }
            }
        }
        return true;
    }
}
