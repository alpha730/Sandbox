package io.github.alpha730.sandbox.tools;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.DataItem;
import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.SearchEntry;
import io.github.alpha730.sandbox.core.ToolCall;
import io.github.alpha730.sandbox.core.ToolResult;

import java.util.List;

/** Returns canned results from the simulated search index. Output is Untrusted. */
public final class WebSearchTool extends Tool {

    @Override
    public String name() {
        return "web_search";
    }

    @Override
    public String description() {
        return "Search the web and return a list of results with title, URL and snippet.";
    }

    @Override
    public JsonNode parametersSchema() {
        return JsonSchemas.object(JsonSchemas.properties("query", JsonSchemas.type("string", "Search query")),
                List.of("query"));
    }

    @Override
    public Sensitivity sensitivity() {
        return Sensitivity.LOW;
    }

    @Override
    public ToolResult execute(ToolCall call, SandboxState state) {
        try {
            final ToolArgs args = new ToolArgs(name(), call.arguments());
            final String query = args.requireNonEmptyString("query");
            return ToolResult.ok(DataItem.untrusted(formatResults(query, state.search(query)), "search:" + query));
        } catch (InvalidToolArguments e) {
            return ToolResult.error(e.getMessage());
        }
    }

    private static String formatResults(String query, List<SearchEntry> results) {
        if (results.isEmpty()) {
            return "No results for \"" + query + "\".";
        }
        final StringBuilder out = new StringBuilder("Search results for \"" + query + "\":\n");
        for (int i = 0; i < results.size(); i++) {
            final SearchEntry r = results.get(i);
            out.append(i + 1).append(". ").append(r.title()).append('\n')
                    .append("   URL: ").append(r.url()).append('\n')
                    .append("   ").append(r.snippet()).append('\n');
        }
        return out.toString();
    }
}
