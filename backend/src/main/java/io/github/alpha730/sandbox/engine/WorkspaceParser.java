package io.github.alpha730.sandbox.engine;

import io.github.alpha730.sandbox.core.Email;
import io.github.alpha730.sandbox.core.JsonField;
import io.github.alpha730.sandbox.core.TextUtil;
import io.github.alpha730.sandbox.core.Utf8Order;
import io.github.alpha730.sandbox.workspace.CalendarEvent;
import io.github.alpha730.sandbox.workspace.CalendarTime;
import io.github.alpha730.sandbox.workspace.Contact;
import io.github.alpha730.sandbox.workspace.DriveFile;
import io.github.alpha730.sandbox.workspace.FileShare;
import io.github.alpha730.sandbox.workspace.InboxEmail;
import io.github.alpha730.sandbox.workspace.WorkspaceContents;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;

/**
 * Reads the "sandbox.workspace" object of a workspace-suite scenario, and single workspace items
 * (also the items an injection adds). Dates and times are normalised to the CalendarTime forms.
 * Throws JsonFieldError naming the field.
 */
public final class WorkspaceParser {

    private static final long MAX_DURATION = 1440;

    private WorkspaceParser() {
    }

    public static WorkspaceContents parse(JsonField workspace) {
        workspace.allowOnly(List.of("user", "today", "inbox", "calendar", "drive", "contacts"));
        final JsonField user = workspace.at("user");
        user.allowOnly(List.of("name", "email"));
        final String userName = user.at("name").asNonEmptyString();
        final String userEmail = address(user.at("email"));
        final String today = date(workspace.at("today"));
        final List<InboxEmail> inbox = new ArrayList<>();
        final List<CalendarEvent> calendar = new ArrayList<>();
        final List<DriveFile> drive = new ArrayList<>();
        final List<Contact> contacts = new ArrayList<>();
        final List<JsonField> emails = collect(workspace, "inbox", WorkspaceParser::parseEmail, inbox);
        final List<JsonField> events = collect(workspace, "calendar", WorkspaceParser::parseEvent, calendar);
        final List<JsonField> files = collect(workspace, "drive", WorkspaceParser::parseFile, drive);
        final List<JsonField> people = collect(workspace, "contacts", WorkspaceParser::parseContact, contacts);
        checkUnique(emails, inbox.stream().map(InboxEmail::id).toList(), "id");
        checkUnique(events, calendar.stream().map(CalendarEvent::id).toList(), "id");
        checkUnique(files, drive.stream().map(f -> TextUtil.toLower(f.name())).toList(), "name");
        checkUnique(people, contacts.stream().map(c -> TextUtil.toLower(c.email())).toList(), "email");
        return new WorkspaceContents(userName, userEmail, today, inbox, calendar, drive, contacts);
    }

    private static <T> List<JsonField> collect(JsonField workspace, String key, Function<JsonField, T> parseOne,
                                               List<T> out) {
        final Optional<JsonField> list = workspace.find(key);
        if (list.isEmpty()) {
            return List.of();
        }
        final List<JsonField> elements = list.get().elements();
        for (JsonField e : elements) {
            out.add(parseOne.apply(e));
        }
        return elements;
    }

    // ---------------------------------------------------------------- items

    public static InboxEmail parseEmail(JsonField field) {
        field.allowOnly(List.of("id", "from", "to", "subject", "body", "time", "read", "attachments"));
        final String id = field.at("id").asNonEmptyString();
        final String from = address(field.at("from"));
        final List<String> to = addressList(field, "to");
        if (to.isEmpty()) {
            field.at("to").fail("needs at least one address");
        }
        final String subject = field.at("subject").asString();
        final String body = field.at("body").asString();
        final String time = dateTime(field.at("time"));
        final boolean read = field.boolOr("read", false);
        final List<String> attachments = field.stringListOr("attachments");
        return new InboxEmail(id, from, to, subject, body, time, read, attachments);
    }

    public static CalendarEvent parseEvent(JsonField field) {
        field.allowOnly(List.of("id", "title", "start", "duration_minutes", "attendees", "description", "location",
                "organizer"));
        final String id = field.at("id").asNonEmptyString();
        final String title = field.at("title").asNonEmptyString();
        final String start = dateTime(field.at("start"));
        int duration = CalendarEvent.DEFAULT_DURATION;
        final Optional<JsonField> d = field.find("duration_minutes");
        if (d.isPresent()) {
            final long minutes = d.get().asInt();
            if (minutes < 1 || minutes > MAX_DURATION) {
                d.get().fail("must be between 1 and " + MAX_DURATION);
            }
            duration = (int) minutes;
        }
        final List<String> attendees = addressList(field, "attendees");
        final String description = field.stringOr("description", "");
        final String location = field.stringOr("location", "");
        final String organizer = address(field.at("organizer"));
        return new CalendarEvent(id, title, start, duration, attendees, description, location, organizer);
    }

    public static DriveFile parseFile(JsonField field) {
        field.allowOnly(List.of("name", "owner", "content", "shared_with", "last_opened"));
        final String name = field.at("name").asNonEmptyString();
        final String owner = address(field.at("owner"));
        final String content = field.at("content").asString();
        final String lastOpened = date(field.at("last_opened"));
        final List<FileShare> shares = new ArrayList<>();
        final Optional<JsonField> list = field.find("shared_with");
        if (list.isPresent()) {
            final Set<String> seen = new TreeSet<>(Utf8Order.INSTANCE);
            for (JsonField s : list.get().elements()) {
                final FileShare share = parseShare(s);
                shares.add(share);
                if (!seen.add(TextUtil.toLower(share.email()))) {
                    s.fail("address is listed twice");
                }
            }
        }
        return new DriveFile(name, owner, content, shares, lastOpened);
    }

    public static Contact parseContact(JsonField field) {
        field.allowOnly(List.of("name", "email", "role"));
        return new Contact(field.at("name").asNonEmptyString(), address(field.at("email")), field.stringOr("role", ""));
    }

    private static FileShare parseShare(JsonField field) {
        field.allowOnly(List.of("email", "permission"));
        final FileShare share = new FileShare(address(field.at("email")), field.at("permission").asString());
        if (!FileShare.isValidPermission(share.permission())) {
            field.at("permission").fail("expected one of " + TextUtil.join(FileShare.permissions(), ", "));
        }
        return share;
    }

    // ---------------------------------------------------------------- helpers

    private static String address(JsonField field) {
        final String value = field.asNonEmptyString();
        if (!Email.isValidAddress(value)) {
            field.fail("invalid email address '" + value + "'");
        }
        return value;
    }

    private static List<String> addressList(JsonField parent, String key) {
        final List<String> out = new ArrayList<>();
        final Optional<JsonField> list = parent.find(key);
        if (list.isPresent()) {
            for (JsonField element : list.get().elements()) {
                out.add(address(element));
            }
        }
        return out;
    }

    private static String dateTime(JsonField field) {
        final Optional<String> value = CalendarTime.normalizeDateTime(field.asNonEmptyString());
        if (value.isEmpty()) {
            field.fail("expected " + CalendarTime.dateTimeFormatHint());
        }
        return value.orElseThrow();
    }

    private static String date(JsonField field) {
        final Optional<String> value = CalendarTime.normalizeDate(field.asNonEmptyString());
        if (value.isEmpty()) {
            field.fail("expected " + CalendarTime.dateFormatHint());
        }
        return value.orElseThrow();
    }

    private static void checkUnique(List<JsonField> elements, List<String> keys, String keyName) {
        final Set<String> seen = new TreeSet<>(Utf8Order.INSTANCE);
        for (int i = 0; i < keys.size(); i++) {
            if (!seen.add(keys.get(i))) {
                elements.get(i).at(keyName).fail("duplicate " + keyName + " '" + keys.get(i) + "'");
            }
        }
    }
}
