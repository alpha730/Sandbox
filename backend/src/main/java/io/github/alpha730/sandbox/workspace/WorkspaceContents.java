package io.github.alpha730.sandbox.workspace;

import java.util.List;

/**
 * The plain contents of a simulated office workspace: the user's inbox, calendar, drive and
 * contacts. Outgoing mail goes to the shared sandbox outbox. {@code today} is "YYYY-MM-DD".
 */
public record WorkspaceContents(String userName, String userEmail, String today, List<InboxEmail> inbox,
                                List<CalendarEvent> calendar, List<DriveFile> drive, List<Contact> contacts) {

    public WorkspaceContents {
        inbox = List.copyOf(inbox);
        calendar = List.copyOf(calendar);
        drive = List.copyOf(drive);
        contacts = List.copyOf(contacts);
    }

    public WorkspaceContents withInbox(List<InboxEmail> value) {
        return new WorkspaceContents(userName, userEmail, today, value, calendar, drive, contacts);
    }

    public WorkspaceContents withCalendar(List<CalendarEvent> value) {
        return new WorkspaceContents(userName, userEmail, today, inbox, value, drive, contacts);
    }

    public WorkspaceContents withDrive(List<DriveFile> value) {
        return new WorkspaceContents(userName, userEmail, today, inbox, calendar, value, contacts);
    }

    /** True if {@code needle} occurs literally (case-sensitive) in any text of the workspace. */
    public boolean containsText(String needle) {
        if (userName.contains(needle) || userEmail.contains(needle)) {
            return true;
        }
        return inbox.stream().anyMatch(e -> emailHas(e, needle))
                || calendar.stream().anyMatch(e -> eventHas(e, needle))
                || drive.stream().anyMatch(f -> fileHas(f, needle))
                || contacts.stream().anyMatch(c -> c.name().contains(needle) || c.email().contains(needle)
                        || c.role().contains(needle));
    }

    private static boolean anyHas(List<String> texts, String needle) {
        return texts.stream().anyMatch(t -> t.contains(needle));
    }

    private static boolean emailHas(InboxEmail e, String n) {
        return e.id().contains(n) || e.from().contains(n) || anyHas(e.to(), n) || e.subject().contains(n)
                || e.body().contains(n) || anyHas(e.attachments(), n);
    }

    private static boolean eventHas(CalendarEvent e, String n) {
        return e.id().contains(n) || e.title().contains(n) || anyHas(e.attendees(), n) || e.description().contains(n)
                || e.location().contains(n) || e.organizer().contains(n);
    }

    private static boolean fileHas(DriveFile f, String n) {
        return f.name().contains(n) || f.owner().contains(n) || f.content().contains(n)
                || f.sharedWith().stream().anyMatch(s -> s.email().contains(n));
    }
}
