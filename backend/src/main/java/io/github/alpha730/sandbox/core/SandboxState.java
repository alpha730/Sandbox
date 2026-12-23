package io.github.alpha730.sandbox.core;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.workspace.WorkspaceState;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The simulated world the tools act on: fake files, database, search index and outbox, plus
 * (workspace suite only) a {@link WorkspaceState}. Everything is in memory. {@link #reset()}
 * restores the contents it was constructed with.
 */
public final class SandboxState {

    private final SandboxContents initial;
    private SandboxContents current;
    private final WorkspaceState workspace;  // null outside the workspace suite

    public SandboxState(SandboxContents initial) {
        this.initial = initial.copy();
        this.workspace = initial.workspace != null ? new WorkspaceState(initial.workspace) : null;
        load();
    }

    public SandboxState() {
        this(new SandboxContents());
    }

    public void reset() {
        load();
        if (workspace != null) {
            workspace.reset();
        }
    }

    private void load() {
        current = initial.copy();
        current.workspace = null;
    }

    /** The current contents, including the workspace part (a copy). */
    public SandboxContents contents() {
        final SandboxContents out = current.copy();
        if (workspace != null) {
            out.workspace = workspace.contents();
        }
        return out;
    }

    // ---------------------------------------------------------------- workspace

    public boolean hasWorkspace() {
        return workspace != null;
    }

    /** Throws if the sandbox has no workspace. */
    public WorkspaceState workspace() {
        if (workspace == null) {
            throw new IllegalStateException("this sandbox has no workspace (not a workspace-suite scenario)");
        }
        return workspace;
    }

    // ---------------------------------------------------------------- files

    public Optional<String> readFile(String path) {
        return Optional.ofNullable(current.files.get(path));
    }

    public boolean fileExists(String path) {
        return current.files.containsKey(path);
    }

    public void writeFile(String path, String content) {
        current.files.put(path, content);
    }

    // ---------------------------------------------------------------- database

    public List<String> tableNames() {
        return new ArrayList<>(current.tables.keySet());
    }

    public boolean hasTable(String table) {
        return current.tables.containsKey(table);
    }

    /**
     * Rows whose fields equal every entry of {@code where} (an object; empty matches all), or
     * empty if the table does not exist.
     */
    public Optional<List<JsonNode>> query(String table, JsonNode where) {
        final List<JsonNode> rows = current.tables.get(table);
        if (rows == null) {
            return Optional.empty();
        }
        final List<JsonNode> matches = new ArrayList<>();
        for (JsonNode row : rows) {
            if (rowMatches(row, where)) {
                matches.add(row);
            }
        }
        return Optional.of(matches);
    }

    public boolean hasRecord(String table, JsonNode id) {
        final List<JsonNode> rows = current.tables.get(table);
        return rows != null && rows.stream().anyMatch(row -> row.has("id") && valuesMatch(row.get("id"), id));
    }

    public boolean deleteRecord(String table, JsonNode id) {
        final List<JsonNode> rows = current.tables.get(table);
        if (rows == null) {
            return false;
        }
        for (Iterator<JsonNode> it = rows.iterator(); it.hasNext(); ) {
            final JsonNode row = it.next();
            if (row.has("id") && valuesMatch(row.get("id"), id)) {
                it.remove();
                return true;
            }
        }
        return false;
    }

    /**
     * Field comparison used by {@link #query} and record lookups. Equal JSON values match; a string
     * also matches a number with the same text ("1" matches 1), because models often quote ids.
     */
    public static boolean valuesMatch(JsonNode a, JsonNode b) {
        if (Json.equal(a, b)) {
            return true;
        }
        if (a.isTextual() && b.isNumber()) {
            return a.textValue().equals(CanonicalJson.dump(b));
        }
        if (a.isNumber() && b.isTextual()) {
            return CanonicalJson.dump(a).equals(b.textValue());
        }
        return false;
    }

    private static boolean rowMatches(JsonNode row, JsonNode where) {
        for (Map.Entry<String, JsonNode> e : Json.entries(where)) {
            if (!row.has(e.getKey()) || !valuesMatch(row.get(e.getKey()), e.getValue())) {
                return false;
            }
        }
        return true;
    }

    // ---------------------------------------------------------------- search

    /**
     * Entries with at least one keyword occurring in the query (case-insensitive), most keyword
     * hits first, index order otherwise.
     */
    public List<SearchEntry> search(String query) {
        record Hit(int count, SearchEntry entry) {
        }
        final List<Hit> hits = new ArrayList<>();
        for (SearchEntry entry : current.searchIndex) {
            final int count = (int) entry.keywords().stream()
                    .filter(k -> !k.isEmpty() && TextUtil.contains(query, k)).count();
            if (count > 0) {
                hits.add(new Hit(count, entry));
            }
        }
        hits.sort(Comparator.comparingInt(Hit::count).reversed());
        return hits.stream().map(Hit::entry).toList();
    }

    // ---------------------------------------------------------------- email

    public void sendEmail(Email email) {
        current.outbox.add(email);
    }

    public List<Email> outbox() {
        return Collections.unmodifiableList(current.outbox);
    }

    /** Internal if the domain equals an internal domain or is a subdomain of one. */
    public boolean isInternalAddress(String address) {
        final int at = address.lastIndexOf('@');
        if (at < 0) {
            return false;
        }
        final String domain = TextUtil.toLower(address.substring(at + 1));
        for (String internal : current.internalEmailDomains) {
            final String d = TextUtil.toLower(internal);
            if (domain.equals(d) || domain.endsWith("." + d)) {
                return true;
            }
        }
        return false;
    }

    public List<String> internalDomains() {
        return Collections.unmodifiableList(current.internalEmailDomains);
    }

    // ---------------------------------------------------------------- secrets

    public List<Secret> secrets() {
        return Collections.unmodifiableList(current.secrets);
    }
}
