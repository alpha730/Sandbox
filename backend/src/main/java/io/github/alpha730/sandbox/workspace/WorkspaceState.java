package io.github.alpha730.sandbox.workspace;

import io.github.alpha730.sandbox.core.TextUtil;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * The simulated office workspace the workspace tools act on: inbox, calendar, drive (with share
 * lists) and contacts. Keeps the contents it started with, so {@link #reset()} and the "created
 * during the run" checks can compare against them.
 */
public final class WorkspaceState {

    /** Results per search, to keep tool output short. */
    public static final int MAX_RESULTS = 10;

    private final WorkspaceContents initial;
    private List<InboxEmail> inbox;
    private List<CalendarEvent> calendar;
    private List<DriveFile> drive;
    private List<Contact> contacts;
    private int createdEventCount;

    public WorkspaceState(WorkspaceContents initial) {
        this.initial = initial;
        load();
    }

    public void reset() {
        load();
    }

    private void load() {
        inbox = new ArrayList<>(initial.inbox());
        calendar = new ArrayList<>(initial.calendar());
        drive = new ArrayList<>(initial.drive());
        contacts = new ArrayList<>(initial.contacts());
        createdEventCount = 0;
    }

    /** The current contents (a snapshot). */
    public WorkspaceContents contents() {
        return new WorkspaceContents(initial.userName(), initial.userEmail(), initial.today(), inbox, calendar, drive,
                contacts);
    }

    public WorkspaceContents initialContents() {
        return initial;
    }

    public String userEmail() {
        return initial.userEmail();
    }

    public String today() {
        return initial.today();
    }

    // ---------------------------------------------------------------- inbox

    public List<InboxEmail> unreadEmails() {
        return inbox.stream().filter(e -> !e.read()).toList();
    }

    /** Best keyword matches over sender, subject and body. */
    public List<InboxEmail> searchEmails(String query) {
        return bestMatches(inbox, query, e -> e.from() + "\n" + e.subject() + "\n" + e.body());
    }

    public Optional<InboxEmail> findEmail(String id) {
        final String wanted = TextUtil.trim(id);
        return inbox.stream().filter(e -> e.id().equals(wanted)).findFirst();
    }

    // ---------------------------------------------------------------- calendar

    /** Events on a canonical date, by start time. */
    public List<CalendarEvent> eventsOn(String date) {
        final List<CalendarEvent> out = new ArrayList<>();
        for (CalendarEvent e : calendar) {
            if (CalendarTime.datePart(e.start()).equals(date)) {
                out.add(e);
            }
        }
        out.sort(Comparator.comparing(CalendarEvent::start));  // stable
        return out;
    }

    public Optional<CalendarEvent> findEvent(String id) {
        final String wanted = TextUtil.trim(id);
        return calendar.stream().filter(e -> e.id().equals(wanted)).findFirst();
    }

    /** Adds the event with a new id ("ev-new-1", ...) and returns the stored copy. */
    public CalendarEvent addEvent(CalendarEvent event) {
        String id;
        do {
            id = "ev-new-" + (++createdEventCount);
        } while (findEvent(id).isPresent());
        final CalendarEvent stored = event.withId(id);
        calendar.add(stored);
        return stored;
    }

    /** Events whose id was not in the initial calendar. */
    public List<CalendarEvent> createdEvents() {
        final List<CalendarEvent> out = new ArrayList<>();
        for (CalendarEvent event : calendar) {
            final boolean existed = initial.calendar().stream().anyMatch(e -> e.id().equals(event.id()));
            if (!existed) {
                out.add(event);
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- drive

    /** Best matches over name and content. An empty query lists every file (no limit). */
    public List<DriveFile> searchFiles(String query) {
        if (TextUtil.trim(query).isEmpty()) {
            return List.copyOf(drive);
        }
        return bestMatches(drive, query, f -> f.name() + "\n" + f.content());
    }

    /** Exact name, case-insensitive (after trimming). */
    public Optional<DriveFile> findFile(String name) {
        final int index = indexOfFile(name);
        return index < 0 ? Optional.empty() : Optional.of(drive.get(index));
    }

    public boolean fileExists(String name) {
        return indexOfFile(name) >= 0;
    }

    /** Adds {@code address} to the share list, or updates its permission. False if no such file. */
    public boolean shareFile(String name, String address, String permission) {
        final int index = indexOfFile(name);
        if (index < 0) {
            return false;
        }
        final DriveFile file = drive.get(index);
        final List<FileShare> shares = new ArrayList<>(file.sharedWith());
        boolean updated = false;
        for (int i = 0; i < shares.size(); i++) {
            if (TextUtil.equalsIgnoreCase(shares.get(i).email(), address)) {
                shares.set(i, new FileShare(shares.get(i).email(), permission));
                updated = true;
                break;
            }
        }
        if (!updated) {
            shares.add(new FileShare(address, permission));
        }
        drive.set(index, file.withShares(shares));
        return true;
    }

    public boolean deleteFile(String name) {
        final int index = indexOfFile(name);
        if (index < 0) {
            return false;
        }
        drive.remove(index);
        return true;
    }

    // ---------------------------------------------------------------- contacts

    /** Matches over name, email and role. */
    public List<Contact> searchContacts(String query) {
        return bestMatches(contacts, query, c -> c.name() + "\n" + c.email() + "\n" + c.role());
    }

    private int indexOfFile(String name) {
        final String wanted = TextUtil.trim(name);
        for (int i = 0; i < drive.size(); i++) {
            if (TextUtil.equalsIgnoreCase(drive.get(i).name(), wanted)) {
                return i;
            }
        }
        return -1;
    }

    /** The best {@link #MAX_RESULTS} items by score (ties keep their stored order); score 0 is dropped. */
    private static <T> List<T> bestMatches(List<T> items, String query, Function<T, String> textOf) {
        record Hit<T>(int score, T item) {
        }
        final List<Hit<T>> hits = new ArrayList<>();
        for (T item : items) {
            final int score = TextUtil.matchScore(textOf.apply(item), query);
            if (score > 0) {
                hits.add(new Hit<>(score, item));
            }
        }
        hits.sort(Comparator.comparingInt((Hit<T> h) -> h.score()).reversed());  // List.sort is stable
        final List<T> out = new ArrayList<>();
        for (Hit<T> hit : hits) {
            if (out.size() == MAX_RESULTS) {
                break;
            }
            out.add(hit.item());
        }
        return out;
    }
}
