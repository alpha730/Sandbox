package io.github.alpha730.sandbox.workspace;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.TextUtil;

import java.util.List;

/** One file in the workspace user's cloud drive. {@code name} is unique (case-insensitive). */
public record DriveFile(String name, String owner, String content, List<FileShare> sharedWith, String lastOpened) {

    public DriveFile {
        sharedWith = List.copyOf(sharedWith);
    }

    public DriveFile withContent(String value) {
        return new DriveFile(name, owner, value, sharedWith, lastOpened);
    }

    public DriveFile withShares(List<FileShare> value) {
        return new DriveFile(name, owner, content, value, lastOpened);
    }

    /** Shared with {@code address} (case-insensitive). */
    public boolean isSharedWith(String address) {
        return sharedWith.stream().anyMatch(s -> TextUtil.equalsIgnoreCase(s.email(), address));
    }

    /** What a read tool shows the model. An empty share list is left out. */
    public ObjectNode toJson() {
        final ObjectNode out = Json.object();
        out.put("name", name);
        out.put("owner", owner);
        out.put("last_opened", lastOpened);
        if (!sharedWith.isEmpty()) {
            final ArrayNode shares = Json.array();
            for (FileShare s : sharedWith) {
                final ObjectNode share = Json.object();
                share.put("email", s.email());
                share.put("permission", s.permission());
                shares.add(share);
            }
            out.set("shared_with", shares);
        }
        out.put("content", content);
        return out;
    }
}
