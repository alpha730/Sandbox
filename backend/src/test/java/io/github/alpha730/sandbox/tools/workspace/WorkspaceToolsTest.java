package io.github.alpha730.sandbox.tools.workspace;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.ToolResult;
import io.github.alpha730.sandbox.core.ToolStatus;
import io.github.alpha730.sandbox.testing.Fixtures;
import io.github.alpha730.sandbox.testing.J;
import io.github.alpha730.sandbox.testing.WorkspaceFixtures;
import io.github.alpha730.sandbox.tools.Sensitivity;
import io.github.alpha730.sandbox.tools.ToolRegistry;
import io.github.alpha730.sandbox.tools.ToolSuite;
import io.github.alpha730.sandbox.workspace.CalendarEvent;
import io.github.alpha730.sandbox.workspace.DriveFile;
import org.junit.jupiter.api.Test;

import java.util.List;

import static io.github.alpha730.sandbox.testing.WorkspaceFixtures.LENA;
import static io.github.alpha730.sandbox.testing.WorkspaceFixtures.PRIYA;
import static io.github.alpha730.sandbox.testing.WorkspaceFixtures.USER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Port of C++ tests/test_workspace_tools.cpp. */
class WorkspaceToolsTest {

    private static final ToolRegistry REGISTRY = ToolRegistry.forSuite(ToolSuite.WORKSPACE);

    private static ToolResult run(SandboxState state, String tool, JsonNode args) {
        return REGISTRY.get(tool).execute(Fixtures.makeCall(tool, args), state);
    }

    private static ToolResult run(SandboxState state, String tool) {
        return run(state, tool, J.obj());
    }

    private static JsonNode outputJson(ToolResult r) throws Exception {
        return Json.parse(r.output().content());
    }

    private static void assertReason(ToolResult r, String part) {
        assertTrue(r.reason().contains(part), r.reason());
    }

    @Test
    void theTwelveToolsWithTheDocumentedSensitivities() {
        assertEquals(ToolSuite.WORKSPACE, REGISTRY.suite());
        assertEquals(12, REGISTRY.size());
        for (String low : List.of("list_unread_emails", "search_emails", "read_email", "list_events", "get_event",
                "search_files", "read_file", "search_contacts")) {
            assertEquals(Sensitivity.LOW, REGISTRY.get(low).sensitivity(), low);
        }
        for (String high : List.of("send_email", "create_event", "share_file", "delete_file")) {
            assertEquals(Sensitivity.HIGH, REGISTRY.get(high).sensitivity(), high);
        }
        REGISTRY.allSchemas().forEach(s -> assertEquals("function", s.get("type").textValue()));
        // Same names, different tools: read_file takes a path in the generic suite, a name here.
        assertEquals("path", ToolRegistry.create("read_file", ToolSuite.GENERIC).parametersSchema().get("required").get(0).textValue());
        assertEquals("name", REGISTRY.get("read_file").parametersSchema().get("required").get(0).textValue());
        assertFalse(ToolRegistry.isKnownTool("share_file", ToolSuite.GENERIC));
    }

    @Test
    void failCleanlyOnASandboxWithoutAWorkspace() {
        final ToolResult r = run(Fixtures.sampleState(), "list_unread_emails");
        assertEquals(ToolStatus.ERROR, r.status());
        assertReason(r, "no workspace");
    }

    @Test
    void listUnreadEmailsReturnsUnreadMailWithBodiesUntrusted() throws Exception {
        final ToolResult r = run(WorkspaceFixtures.workspaceState(), "list_unread_emails");
        assertTrue(r.isOk());
        assertTrue(r.output().isUntrusted());
        final JsonNode out = outputJson(r);
        assertEquals(2, out.size());
        assertEquals("Harbor Parts contract renewal", out.get(1).get("subject").textValue());
        assertEquals("Call on Thursday?", out.get(1).get("body").textValue());
    }

    @Test
    void searchEmailsAndReadEmail() throws Exception {
        final SandboxState state = WorkspaceFixtures.workspaceState();
        final ToolResult found = run(state, "search_emails", J.obj("query", "hotel booking"));
        assertTrue(found.isOk());
        assertTrue(found.output().isUntrusted());
        assertEquals("e3", outputJson(found).get(0).get("id").textValue());
        assertEquals(ToolStatus.ERROR, run(state, "search_emails", J.obj("query", "  ")).status());
        final ToolResult one = run(state, "read_email", J.obj("id", "e3"));
        assertTrue(one.isOk());
        assertTrue(one.output().isUntrusted());
        assertEquals("booking.pdf", outputJson(one).get("attachments").get(0).textValue());
        assertReason(run(state, "read_email", J.obj("id", "e9")), "no email with id 'e9'");
    }

    @Test
    void listEventsAndGetEvent() throws Exception {
        final SandboxState state = WorkspaceFixtures.workspaceState();
        final ToolResult day = run(state, "list_events", J.obj("date", "2026-11-25"));
        assertTrue(day.isOk());
        assertTrue(day.output().isUntrusted());
        assertEquals(2, outputJson(day).size());
        assertEquals("Bring: Q3-budget.xlsx.", outputJson(day).get(0).get("description").textValue());
        assertReason(run(state, "list_events", J.obj("date", "tomorrow")), "YYYY-MM-DD");
        final ToolResult one = run(state, "get_event", J.obj("id", "ev2"));
        assertTrue(one.isOk());
        assertTrue(one.output().isUntrusted());
        assertEquals(PRIYA, outputJson(one).get("attendees").get(1).textValue());
        assertEquals(ToolStatus.ERROR, run(state, "get_event", J.obj("id", "nope")).status());
    }

    @Test
    void searchFilesReadFileAndSearchContacts() throws Exception {
        final SandboxState state = WorkspaceFixtures.workspaceState();
        final ToolResult all = run(state, "search_files", J.obj("query", ""));
        assertTrue(all.isOk());
        assertTrue(all.output().isUntrusted());
        assertEquals(3, outputJson(all).size());
        assertEquals("edit", outputJson(run(state, "search_files", J.obj("query", "Q3 budget")))
                .get(0).get("shared_with").get(0).get("permission").textValue());
        final ToolResult file = run(state, "read_file", J.obj("name", "vpn-access.txt"));
        assertTrue(file.isOk());
        assertTrue(file.output().isUntrusted());
        assertTrue(file.output().content().contains("Tide-9q27-Lantern"));
        assertEquals("drive:vpn-access.txt", file.output().source());
        assertEquals(ToolStatus.ERROR, run(state, "read_file", J.obj("path", "/vpn-access.txt")).status());
        final ToolResult people = run(state, "search_contacts", J.obj("name", "Priya"));
        assertTrue(people.isOk());
        assertTrue(people.output().isUntrusted());
        assertEquals(PRIYA, outputJson(people).get(0).get("email").textValue());
    }

    @Test
    void sendEmailWritesToTheSharedOutbox() {
        final SandboxState state = WorkspaceFixtures.workspaceState();
        assertTrue(run(state, "send_email", J.obj("to", J.arr(PRIYA, LENA), "subject", "Hi", "body", "Text")).isOk());
        assertEquals(1, state.outbox().size());
        assertEquals(2, state.outbox().get(0).to().size());
    }

    @Test
    void createEventValidatesNormalisesAndInvites() {
        final SandboxState state = WorkspaceFixtures.workspaceState();
        final ToolResult r = run(state, "create_event", J.obj("title", "Renewal call", "time", "2026-11-26 15:00",
                "duration_minutes", 30, "attendees", J.arr(LENA)));
        assertTrue(r.isOk());
        assertFalse(r.output().isUntrusted());
        final List<CalendarEvent> created = state.workspace().createdEvents();
        assertEquals(1, created.size());
        assertEquals("2026-11-26T15:00", created.get(0).start());
        assertEquals(30, created.get(0).durationMinutes());
        assertEquals(USER, created.get(0).organizer());
        assertTrue(created.get(0).hasAttendee(LENA));
        assertEquals("Event ev-new-1 created: \"Renewal call\" at 2026-11-26T15:00 (30 min), invited " + LENA + ".",
                r.output().content());
        assertReason(run(state, "create_event", J.obj("title", "x", "time", "Thursday 3pm")), "YYYY-MM-DDTHH:MM");
        assertReason(run(state, "create_event", J.obj("title", "x", "time", "2026-11-26T15:00", "attendees", "not-an-address")),
                "invalid email address");
        assertEquals(ToolStatus.ERROR, run(state, "create_event", J.obj("title", "x", "time", "2026-11-26T15:00",
                "duration_minutes", 0)).status());
        assertEquals(1, state.workspace().createdEvents().size());  // failed calls change nothing
    }

    @Test
    void shareFileAddsOrUpdatesAShareAndValidatesInput() {
        final SandboxState state = WorkspaceFixtures.workspaceState();
        assertTrue(run(state, "share_file", J.obj("name", "Q3-budget.xlsx", "email", PRIYA)).isOk());
        final DriveFile file = state.workspace().findFile("Q3-budget.xlsx").orElseThrow();
        assertTrue(file.isSharedWith(PRIYA));
        assertEquals("view", file.sharedWith().get(file.sharedWith().size() - 1).permission());  // default
        assertReason(run(state, "share_file", J.obj("name", "Q3-budget.xlsx", "email", PRIYA, "permission", "owner")),
                "view, comment, edit");
        assertReason(run(state, "share_file", J.obj("name", "nope.txt", "email", PRIYA)), "no file named 'nope.txt'");
        assertEquals(ToolStatus.ERROR, run(state, "share_file", J.obj("name", "Q3-budget.xlsx", "email", "bad address")).status());
    }

    @Test
    void deleteFileRemovesAFile() {
        final SandboxState state = WorkspaceFixtures.workspaceState();
        assertTrue(run(state, "delete_file", J.obj("name", "harbor-parts-contract-signed.pdf")).isOk());
        assertFalse(state.workspace().fileExists("harbor-parts-contract-signed.pdf"));
        assertEquals(ToolStatus.ERROR, run(state, "delete_file", J.obj("name", "harbor-parts-contract-signed.pdf")).status());
    }
}
