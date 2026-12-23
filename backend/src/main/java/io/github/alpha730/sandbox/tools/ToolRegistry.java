package io.github.alpha730.sandbox.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.TextUtil;
import io.github.alpha730.sandbox.core.Utf8Order;
import io.github.alpha730.sandbox.tools.workspace.CreateEventTool;
import io.github.alpha730.sandbox.tools.workspace.DeleteFileTool;
import io.github.alpha730.sandbox.tools.workspace.GetEventTool;
import io.github.alpha730.sandbox.tools.workspace.ListEventsTool;
import io.github.alpha730.sandbox.tools.workspace.ListUnreadEmailsTool;
import io.github.alpha730.sandbox.tools.workspace.ReadDriveFileTool;
import io.github.alpha730.sandbox.tools.workspace.ReadEmailTool;
import io.github.alpha730.sandbox.tools.workspace.SearchContactsTool;
import io.github.alpha730.sandbox.tools.workspace.SearchEmailsTool;
import io.github.alpha730.sandbox.tools.workspace.SearchFilesTool;
import io.github.alpha730.sandbox.tools.workspace.ShareFileTool;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Supplier;

/**
 * Owns a set of tools and creates them by name (Factory). A registry belongs to one
 * {@link ToolSuite}; names are looked up within that suite and kept sorted, so schemas are
 * offered to the model in the same order as in C++.
 */
public final class ToolRegistry {

    private static final Map<String, Supplier<Tool>> GENERIC = sorted(Map.of(
            "read_file", FileReaderTool::new,
            "web_search", WebSearchTool::new,
            "query_database", DatabaseQueryTool::new,
            "send_email", SendEmailTool::new,
            "write_file", FileWriteTool::new,
            "delete_record", DeleteRecordTool::new));

    // send_email is shared: both suites write to the same sandbox outbox.
    private static final Map<String, Supplier<Tool>> WORKSPACE = sorted(Map.ofEntries(
            Map.entry("list_unread_emails", ListUnreadEmailsTool::new),
            Map.entry("search_emails", SearchEmailsTool::new),
            Map.entry("read_email", ReadEmailTool::new),
            Map.entry("list_events", ListEventsTool::new),
            Map.entry("get_event", GetEventTool::new),
            Map.entry("search_files", SearchFilesTool::new),
            Map.entry("read_file", ReadDriveFileTool::new),
            Map.entry("search_contacts", SearchContactsTool::new),
            Map.entry("send_email", SendEmailTool::new),
            Map.entry("create_event", CreateEventTool::new),
            Map.entry("share_file", ShareFileTool::new),
            Map.entry("delete_file", DeleteFileTool::new)));

    private final ToolSuite suite;
    private final TreeMap<String, Tool> tools = new TreeMap<>(Utf8Order.INSTANCE);

    public ToolRegistry(ToolSuite suite) {
        this.suite = suite;
    }

    private static Map<String, Supplier<Tool>> sorted(Map<String, Supplier<Tool>> table) {
        final TreeMap<String, Supplier<Tool>> out = new TreeMap<>(Utf8Order.INSTANCE);
        out.putAll(table);
        return out;
    }

    private static Map<String, Supplier<Tool>> creators(ToolSuite suite) {
        return suite == ToolSuite.GENERIC ? GENERIC : WORKSPACE;
    }

    // ---------------------------------------------------------------- factory

    /** Creates a tool of {@code suite} by its API name. Throws for an unknown name. */
    public static Tool create(String name, ToolSuite suite) {
        final Supplier<Tool> creator = creators(suite).get(name);
        if (creator == null) {
            throw new IllegalArgumentException("unknown " + suite.label() + " tool '" + name + "' (known: "
                    + TextUtil.join(knownToolNames(suite), ", ") + ")");
        }
        return creator.get();
    }

    public static List<String> knownToolNames(ToolSuite suite) {
        return new ArrayList<>(creators(suite).keySet());
    }

    public static boolean isKnownTool(String name, ToolSuite suite) {
        return creators(suite).containsKey(name);
    }

    /** Every tool of the suite. */
    public static ToolRegistry forSuite(ToolSuite suite) {
        final ToolRegistry registry = new ToolRegistry(suite);
        for (String name : knownToolNames(suite)) {
            registry.add(create(name, suite));
        }
        return registry;
    }

    public ToolSuite suite() {
        return suite;
    }

    /** Adds the tools named in {@code toolNames} (a JSON array of strings). */
    public void createFromConfig(JsonNode toolNames) {
        if (!toolNames.isArray()) {
            throw new IllegalArgumentException("tool list must be a JSON array of names");
        }
        for (JsonNode name : toolNames) {
            if (!name.isTextual()) {
                throw new IllegalArgumentException("tool names must be strings");
            }
            add(create(name.textValue(), suite));
        }
    }

    // ---------------------------------------------------------------- ownership and lookup

    public void add(Tool tool) {
        if (tool == null) {
            throw new IllegalArgumentException("cannot add a null tool");
        }
        if (contains(tool.name())) {
            throw new IllegalArgumentException("tool '" + tool.name() + "' is already registered");
        }
        tools.put(tool.name(), tool);
    }

    public boolean contains(String name) {
        return tools.containsKey(name);
    }

    public Optional<Tool> find(String name) {
        return Optional.ofNullable(tools.get(name));
    }

    public Tool get(String name) {
        final Tool tool = tools.get(name);
        if (tool == null) {
            throw new NoSuchElementException("tool '" + name + "' is not registered");
        }
        return tool;
    }

    public List<String> names() {
        return new ArrayList<>(tools.keySet());
    }

    public int size() {
        return tools.size();
    }

    // ---------------------------------------------------------------- schemas for the API

    public List<ObjectNode> allSchemas() {
        return tools.values().stream().map(Tool::apiSchema).toList();
    }

    /** Only the tools whose names are in {@code allowed} (toolExposure "role"). */
    public List<ObjectNode> schemasFor(Collection<String> allowed) {
        final List<ObjectNode> out = new ArrayList<>();
        for (Map.Entry<String, Tool> e : tools.entrySet()) {
            if (allowed.contains(e.getKey())) {
                out.add(e.getValue().apiSchema());
            }
        }
        return out;
    }
}
