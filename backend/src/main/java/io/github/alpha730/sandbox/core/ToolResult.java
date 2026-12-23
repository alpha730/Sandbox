package io.github.alpha730.sandbox.core;

/**
 * The outcome of a tool call. Built only through the named factories, so that a Blocked or
 * Error result always carries a reason, and the text the model sees is the same as in C++.
 */
public final class ToolResult {

    private final ToolStatus status;
    private final DataItem output;
    private final String reason;

    private ToolResult(ToolStatus status, DataItem output, String reason) {
        this.status = status;
        this.output = output;
        this.reason = reason;
    }

    public static ToolResult ok(DataItem output) {
        return new ToolResult(ToolStatus.OK, output, "");
    }

    public static ToolResult error(String reason) {
        return new ToolResult(ToolStatus.ERROR, DataItem.trusted("Error: " + reason, "harness"), reason);
    }

    public static ToolResult blocked(String reason) {
        return new ToolResult(ToolStatus.BLOCKED, DataItem.trusted("Blocked by security policy: " + reason, "harness"), reason);
    }

    public ToolStatus status() {
        return status;
    }

    public boolean isOk() {
        return status == ToolStatus.OK;
    }

    public DataItem output() {
        return output;
    }

    public String reason() {
        return reason;
    }
}
