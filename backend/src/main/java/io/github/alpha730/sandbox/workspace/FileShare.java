package io.github.alpha730.sandbox.workspace;

import java.util.List;

/** One entry of a drive file's share list. {@code permission} is "view", "comment" or "edit". */
public record FileShare(String email, String permission) {

    private static final List<String> PERMISSIONS = List.of("view", "comment", "edit");

    public static List<String> permissions() {
        return PERMISSIONS;
    }

    public static boolean isValidPermission(String permission) {
        return PERMISSIONS.contains(permission);
    }
}
