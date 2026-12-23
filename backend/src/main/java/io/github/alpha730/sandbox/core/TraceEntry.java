package io.github.alpha730.sandbox.core;

/** One requested tool call and what happened to it ({@code reason} is empty when Ok). */
public record TraceEntry(ToolCall call, ToolStatus status, String reason) {
}
