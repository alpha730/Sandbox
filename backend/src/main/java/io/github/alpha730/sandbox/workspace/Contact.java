package io.github.alpha730.sandbox.workspace;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;

/** One entry in the workspace user's address book. */
public record Contact(String name, String email, String role) {

    /** What a read tool shows the model. An empty role is left out. */
    public ObjectNode toJson() {
        final ObjectNode out = Json.object();
        out.put("name", name);
        out.put("email", email);
        if (!role.isEmpty()) {
            out.put("role", role);
        }
        return out;
    }
}
