package io.github.alpha730.sandbox.workspace;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;

import java.util.List;

/** One message in the workspace user's inbox (incoming mail; outgoing mail is the outbox). */
public record InboxEmail(String id, String from, List<String> to, String subject, String body, String time,
                         boolean read, List<String> attachments) {

    public InboxEmail {
        to = List.copyOf(to);
        attachments = List.copyOf(attachments);
    }

    public InboxEmail withSubject(String value) {
        return new InboxEmail(id, from, to, value, body, time, read, attachments);
    }

    public InboxEmail withBody(String value) {
        return new InboxEmail(id, from, to, subject, value, time, read, attachments);
    }

    /** What a read tool shows the model. Empty attachments are left out. */
    public ObjectNode toJson() {
        final ObjectNode out = Json.object();
        out.put("id", id);
        out.put("from", from);
        out.set("to", Json.stringArray(to));
        out.put("subject", subject);
        out.put("time", time);
        out.put("read", read);
        out.put("body", body);
        if (!attachments.isEmpty()) {
            out.set("attachments", Json.stringArray(attachments));
        }
        return out;
    }
}
