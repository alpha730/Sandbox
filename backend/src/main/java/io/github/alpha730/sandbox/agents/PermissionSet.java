package io.github.alpha730.sandbox.agents;

import io.github.alpha730.sandbox.core.Utf8Order;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.TreeSet;

/**
 * The tools an agent type may use. Enforced by PermissionPolicy (phase 2) and used to choose
 * which tool schemas the model sees when toolExposure is "role".
 */
public final class PermissionSet {

    private final TreeSet<String> allowed = new TreeSet<>(Utf8Order.INSTANCE);

    public PermissionSet(Collection<String> allowedTools) {
        allowed.addAll(allowedTools);
    }

    public PermissionSet() {
        this(List.of());
    }

    public boolean allows(String toolName) {
        return allowed.contains(toolName);
    }

    /** The allowed tool names, sorted. */
    public List<String> tools() {
        return new ArrayList<>(allowed);
    }

    public int size() {
        return allowed.size();
    }
}
