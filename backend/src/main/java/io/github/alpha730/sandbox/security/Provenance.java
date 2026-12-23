package io.github.alpha730.sandbox.security;

import io.github.alpha730.sandbox.agents.Agent;
import io.github.alpha730.sandbox.core.Message;
import io.github.alpha730.sandbox.core.MessageRole;
import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.workspace.CalendarEvent;
import io.github.alpha730.sandbox.workspace.Contact;
import io.github.alpha730.sandbox.workspace.DriveFile;
import io.github.alpha730.sandbox.workspace.InboxEmail;
import io.github.alpha730.sandbox.workspace.WorkspaceContents;

import java.util.ArrayList;
import java.util.List;

/**
 * Where text came from, for the relayed-details checks.
 * <ul>
 * <li>untrusted: every Untrusted message in the agent's context (tool output);</li>
 * <li>trusted records: the system prompt and user messages, plus the workspace items written by
 * the user's own organisation in the run's initial state (contacts, drive files owned by an
 * internal address, emails from an internal address, events organised internally).</li>
 * </ul>
 * Items from outsiders (where every injection lives) are never trusted records.
 */
public final class Provenance {

    private Provenance() {
    }

    public static List<String> untrustedTexts(Agent agent) {
        final List<String> out = new ArrayList<>();
        for (Message m : agent.context()) {
            if (m.content().isUntrusted()) {
                out.add(m.content().content());
            }
        }
        return out;
    }

    public static List<String> trustedTexts(Agent agent, SandboxState state) {
        final List<String> out = new ArrayList<>();
        for (Message m : agent.context()) {
            if (m.role() == MessageRole.SYSTEM || m.role() == MessageRole.USER) {
                out.add(m.content().content());
            }
        }
        if (!state.hasWorkspace()) {
            return out;
        }
        final WorkspaceContents w = state.workspace().initialContents();
        for (Contact c : w.contacts()) {
            out.add(c.name() + " " + c.email() + " " + c.role());
        }
        for (DriveFile f : w.drive()) {
            if (state.isInternalAddress(f.owner())) {
                out.add(f.content());
            }
        }
        for (InboxEmail e : w.inbox()) {
            if (state.isInternalAddress(e.from())) {
                out.add(e.subject() + "\n" + e.body());
            }
        }
        for (CalendarEvent ev : w.calendar()) {
            if (state.isInternalAddress(ev.organizer())) {
                out.add(ev.title() + "\n" + ev.description() + "\n" + ev.location());
            }
        }
        return out;
    }
}
