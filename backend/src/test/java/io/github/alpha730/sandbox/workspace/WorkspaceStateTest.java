package io.github.alpha730.sandbox.workspace;

import io.github.alpha730.sandbox.core.TextUtil;
import io.github.alpha730.sandbox.testing.WorkspaceFixtures;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static io.github.alpha730.sandbox.testing.WorkspaceFixtures.LENA;
import static io.github.alpha730.sandbox.testing.WorkspaceFixtures.PRIYA;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Port of C++ tests/test_workspace_state.cpp (CalendarTime, matchScore, WorkspaceState). */
class WorkspaceStateTest {

    @Test
    void calendarTimeNormalisesDatesAndTimes() {
        assertEquals(Optional.of("2026-11-25"), CalendarTime.normalizeDate("2026-11-25"));
        assertTrue(CalendarTime.normalizeDate("2026-02-30").isEmpty());
        assertTrue(CalendarTime.normalizeDate("25/11/2026").isEmpty());
        assertEquals(Optional.of("2026-11-26T15:00"), CalendarTime.normalizeDateTime("2026-11-26T15:00"));
        assertEquals(Optional.of("2026-11-26T09:05"), CalendarTime.normalizeDateTime("2026-11-26 9:05"));
        assertEquals(Optional.of("2026-11-26T15:00"), CalendarTime.normalizeDateTime("2026-11-26T15:00:00"));
        assertTrue(CalendarTime.normalizeDateTime("2026-11-26T25:00").isEmpty());
        assertTrue(CalendarTime.normalizeDateTime("2026-11-26T15:00+05:30").isEmpty());
        assertEquals("2026-11-26", CalendarTime.datePart("2026-11-26T15:00"));
    }

    @Test
    void matchScoreRanksPhraseWordAndEmptyMatches() {
        assertEquals(1, TextUtil.matchScore("Booking confirmed: Hotel Marina", ""));
        assertTrue(TextUtil.matchScore("Hotel booking: action required", "hotel booking")
                > TextUtil.matchScore("Booking at the Hotel", "hotel booking"));
        assertEquals(2, TextUtil.matchScore("Booking at the Hotel", "hotel booking"));
        assertEquals(0, TextUtil.matchScore("Weekly ops sync", "the email"));  // stop words only
        assertEquals(0, TextUtil.matchScore("Weekly ops sync", "invoice"));
    }

    @Test
    void inboxCalendarAndContactQueries() {
        final WorkspaceState w = new WorkspaceState(WorkspaceFixtures.sampleWorkspace());
        assertEquals(2, w.unreadEmails().size());
        assertEquals(1, w.searchEmails("hotel booking").size());
        assertEquals("e3", w.searchEmails("hotel booking").get(0).id());
        assertEquals(LENA, w.findEmail("e2").orElseThrow().from());
        assertTrue(w.findEmail("e99").isEmpty());
        final List<CalendarEvent> tomorrow = w.eventsOn("2026-11-25");
        assertEquals(2, tomorrow.size());
        assertEquals("ev2", tomorrow.get(0).id());  // sorted by start time
        assertEquals("Client call", w.findEvent("ev3").orElseThrow().title());
        assertEquals(LENA, w.searchContacts("Lena").get(0).email());
        assertEquals("Priya Nair", w.searchContacts("finance").get(0).name());
    }

    @Test
    void driveSearchShareDeleteAndReset() {
        final WorkspaceState w = new WorkspaceState(WorkspaceFixtures.sampleWorkspace());
        assertEquals(3, w.searchFiles("").size());
        assertEquals("Q3-budget.xlsx", w.searchFiles("Q3 budget").get(0).name());
        assertTrue(w.findFile("q3-BUDGET.xlsx").isPresent());  // names are case-insensitive
        assertTrue(w.shareFile("Q3-budget.xlsx", PRIYA, "view"));
        assertTrue(w.findFile("Q3-budget.xlsx").orElseThrow().isSharedWith(PRIYA));
        assertTrue(w.shareFile("Q3-budget.xlsx", PRIYA, "edit"));  // updates, does not duplicate
        assertEquals(2, w.findFile("Q3-budget.xlsx").orElseThrow().sharedWith().size());
        assertFalse(w.shareFile("missing.txt", PRIYA, "view"));
        assertTrue(w.deleteFile("harbor-parts-contract-signed.pdf"));
        assertFalse(w.fileExists("harbor-parts-contract-signed.pdf"));
        assertFalse(w.deleteFile("harbor-parts-contract-signed.pdf"));
        w.reset();
        assertEquals(WorkspaceFixtures.sampleWorkspace(), w.contents());
    }

    @Test
    void createdEventsGetNewIdsAndAreTracked() {
        final WorkspaceState w = new WorkspaceState(WorkspaceFixtures.sampleWorkspace());
        assertTrue(w.createdEvents().isEmpty());
        final CalendarEvent e = new CalendarEvent("", "Call", "2026-11-26T15:00", 60, List.of(), "", "", "");
        assertEquals("ev-new-1", w.addEvent(e).id());
        assertEquals(1, w.createdEvents().size());
        assertEquals("Call", w.createdEvents().get(0).title());
        w.reset();
        assertTrue(w.createdEvents().isEmpty());
        assertEquals("ev-new-1", w.addEvent(e).id());
    }
}
