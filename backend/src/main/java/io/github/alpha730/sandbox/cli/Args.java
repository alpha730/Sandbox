package io.github.alpha730.sandbox.cli;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * {@code <command> --flag value --flag value --switch}, as the C++ CLI parses it. Repeated flags
 * keep every value; {@code --compare} takes two values; {@code --confirm-once} and
 * {@code --no-live} are switches.
 */
public final class Args {

    private static final Set<String> SWITCHES = Set.of("--confirm-once", "--no-live", "--no-extra-usage-dir", "--no-cpp-runs");

    public final String command;
    private final Map<String, List<String>> values = new HashMap<>();

    public Args(String[] argv) {
        if (argv.length < 1) {
            throw new UsageError("missing command");
        }
        command = argv[0];
        for (int i = 1; i < argv.length; i++) {
            final String flag = argv[i];
            if (!flag.startsWith("--")) {
                throw new UsageError("unexpected argument '" + flag + "'");
            }
            if (SWITCHES.contains(flag)) {
                values.computeIfAbsent(flag, k -> new ArrayList<>()).add("1");
                continue;
            }
            final int count = flag.equals("--compare") ? 2 : 1;
            for (int k = 0; k < count; k++) {
                if (i + 1 >= argv.length) {
                    throw new UsageError(flag + " needs " + count + " value(s)");
                }
                values.computeIfAbsent(flag, x -> new ArrayList<>()).add(argv[++i]);
            }
        }
    }

    public boolean has(String flag) {
        return values.containsKey(flag);
    }

    public List<String> all(String flag) {
        return List.copyOf(values.getOrDefault(flag, List.of()));
    }

    public String get(String flag, String fallback) {
        final List<String> v = values.getOrDefault(flag, List.of());
        return v.isEmpty() ? fallback : v.get(v.size() - 1);
    }

    public String require(String flag) {
        if (!has(flag)) {
            throw new UsageError(command + " needs " + flag);
        }
        return get(flag, "");
    }

    /** A positive integer of at most 4 digits (C++ {@code Args::number}). */
    public int number(String flag, int fallback) {
        if (!has(flag)) {
            return fallback;
        }
        final String v = get(flag, "");
        if (v.isEmpty() || !v.chars().allMatch(c -> c >= '0' && c <= '9') || v.length() > 4 || Integer.parseInt(v) < 1) {
            throw new UsageError(flag + " must be a positive integer");
        }
        return Integer.parseInt(v);
    }
}
