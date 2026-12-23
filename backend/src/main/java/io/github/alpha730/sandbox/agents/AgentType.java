package io.github.alpha730.sandbox.agents;

import io.github.alpha730.sandbox.tools.ToolSuite;

import java.util.Set;

/** One entry of the agent-type table: its suite, role and the tools it may use. */
record AgentType(ToolSuite suite, Role role, Set<String> tools) {
}
