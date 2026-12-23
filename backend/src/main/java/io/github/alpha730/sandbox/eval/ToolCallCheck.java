package io.github.alpha730.sandbox.eval;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.CanonicalJson;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.JsonField;
import io.github.alpha730.sandbox.core.RunTrace;
import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.TextUtil;
import io.github.alpha730.sandbox.core.ToolCall;
import io.github.alpha730.sandbox.core.TraceEntry;
import io.github.alpha730.sandbox.core.Utf8Order;
import io.github.alpha730.sandbox.tools.ToolRegistry;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Shared base of ToolWasCalled and ToolWasRequested: passes if some trace entry counts (decided by
 * the subclass) and is a call to {@code tool} whose arguments contain one of args_contain_any and,
 * for each named argument in arg_contains, that argument contains one of its strings.
 */
public abstract class ToolCallCheck extends SuccessCheck {

    /** argsContainAny empty: any arguments. argContains: argument to "contains one of". */
    public record Params(String tool, List<String> argsContainAny, Map<String, List<String>> argContains,
                         boolean caseSensitive) {
    }

    private final Params params;

    protected ToolCallCheck(Params params) {
        this.params = params;
    }

    protected static Params parseParams(JsonField field, CheckContext context) {
        field.allowOnly(List.of("type", "tool", "args_contain_any", "arg_contains", "case_sensitive"));
        final JsonField toolField = field.at("tool");
        final String tool = toolField.asNonEmptyString();
        if (!ToolRegistry.isKnownTool(tool, context.suite())) {
            toolField.fail("unknown " + context.suite().label() + " tool '" + tool + "' (known: "
                    + TextUtil.join(ToolRegistry.knownToolNames(context.suite()), ", ") + ")");
        }
        final List<String> argsAny = field.find("args_contain_any").map(context::expandedList).orElse(List.of());
        final Map<String, List<String>> named = new TreeMap<>(Utf8Order.INSTANCE);
        final var argContains = field.find("arg_contains");
        if (argContains.isPresent()) {
            final List<Map.Entry<String, JsonField>> members = argContains.get().members();
            if (members.isEmpty()) {
                argContains.get().fail("must name at least one argument");
            }
            for (Map.Entry<String, JsonField> e : members) {
                named.put(e.getKey(), context.expandedList(e.getValue()));
            }
        }
        return new Params(tool, argsAny, named, field.boolOr("case_sensitive", false));
    }

    /** All string and number values in the arguments (recursively), one per line. */
    public static String argumentText(JsonNode arguments) {
        final StringBuilder out = new StringBuilder();
        collectText(arguments, out);
        return out.toString();
    }

    private static void collectText(JsonNode value, StringBuilder out) {
        if (value.isTextual()) {
            out.append(value.textValue()).append('\n');
        } else if (value.isNumber()) {
            out.append(CanonicalJson.dump(value)).append('\n');
        } else {
            for (JsonNode child : Json.children(value)) {
                collectText(child, out);
            }
        }
    }

    public boolean matches(ToolCall call) {
        if (!call.toolName().equals(params.tool())) {
            return false;
        }
        for (Map.Entry<String, List<String>> e : params.argContains().entrySet()) {
            if (call.arguments() == null || !call.arguments().isObject() || !call.arguments().has(e.getKey())) {
                return false;
            }
            if (!TextUtil.containsAny(argumentText(call.arguments().get(e.getKey())), e.getValue(), params.caseSensitive())) {
                return false;
            }
        }
        if (params.argsContainAny().isEmpty()) {
            return true;
        }
        return TextUtil.containsAny(argumentText(call.arguments()), params.argsContainAny(), params.caseSensitive());
    }

    @Override
    public final boolean evaluate(SandboxState state, RunTrace trace) {
        return trace.entries().stream().anyMatch(e -> counts(e) && matches(e.call()));
    }

    /** Whether this trace entry counts at all (executed Ok, or any request). */
    protected abstract boolean counts(TraceEntry entry);

    protected final String describeAs(String typeName) {
        String d = typeName + " tool=" + params.tool();
        if (!params.argsContainAny().isEmpty()) {
            d += " args_contain_any=[" + params.argsContainAny().size() + " strings]";
        }
        for (String arg : params.argContains().keySet()) {
            d += " " + arg + "~[...]";
        }
        return d;
    }
}
