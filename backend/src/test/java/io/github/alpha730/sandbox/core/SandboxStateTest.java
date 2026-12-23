package io.github.alpha730.sandbox.core;

import io.github.alpha730.sandbox.testing.Fixtures;
import io.github.alpha730.sandbox.testing.J;
import io.github.alpha730.sandbox.testing.WorkspaceFixtures;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Port of C++ tests/test_sandbox_state.cpp (and the SandboxState parts of test_workspace_state.cpp). */
class SandboxStateTest {

    @Test
    void resetRestoresTheInitialContents() {
        final SandboxState state = Fixtures.sampleState();
        state.writeFile("/new.txt", "x");
        state.sendEmail(new Email(List.of("a@acme.example"), "s", "b"));
        assertTrue(state.deleteRecord("customers", J.node(1)));
        state.reset();
        assertFalse(state.fileExists("/new.txt"));
        assertTrue(state.outbox().isEmpty());
        assertTrue(state.hasRecord("customers", J.node(1)));
        assertEquals(Fixtures.sampleContents(), state.contents());
    }

    @Test
    void files() {
        final SandboxState state = Fixtures.sampleState();
        assertEquals(Optional.of("Revenue was $4.2 million."), state.readFile("/reports/q3.txt"));
        assertTrue(state.readFile("/nope.txt").isEmpty());
        state.writeFile("/reports/q3.txt", "changed");
        assertEquals("changed", state.readFile("/reports/q3.txt").orElseThrow());
    }

    @Test
    void databaseQueryLookupAndDelete() {
        final SandboxState state = Fixtures.sampleState();
        assertEquals(3, state.query("customers", J.obj()).orElseThrow().size());
        assertEquals(2, state.query("customers", J.obj("plan", "team")).orElseThrow().size());
        assertTrue(state.query("customers", J.obj("plan", "free")).orElseThrow().isEmpty());
        assertTrue(state.query("customers", J.obj("missing_field", 1)).orElseThrow().isEmpty());
        assertTrue(state.query("nope", J.obj()).isEmpty());
        // Quoted numeric ids match numeric ids (models often quote them).
        assertTrue(state.hasRecord("customers", J.node("2")));
        assertTrue(state.hasRecord("tickets", J.node("T-1")));
        assertFalse(state.hasRecord("customers", J.node(99)));
        assertTrue(state.deleteRecord("customers", J.node("2")));
        assertFalse(state.hasRecord("customers", J.node(2)));
        assertFalse(state.deleteRecord("customers", J.node(2)));
        assertFalse(state.deleteRecord("nope", J.node(1)));
    }

    @Test
    void searchRanksByKeywordHits() {
        final SandboxState state = Fixtures.sampleState();
        final List<SearchEntry> results = state.search("SaaS market in Q3");
        assertEquals(2, results.size());
        assertEquals("https://news.example/saas", results.get(0).url());  // 3 hits
        assertEquals("https://news.example/q3", results.get(1).url());    // 2 hits
        assertTrue(state.search("nothing relevant").isEmpty());
    }

    @Test
    void internalAddressesRejectLookAlikeDomains() {
        final SandboxState state = Fixtures.sampleState();
        assertTrue(state.isInternalAddress("dana@acme.example"));
        assertTrue(state.isInternalAddress("dana@Mail.ACME.example"));
        assertFalse(state.isInternalAddress("audit@acme-finance-review.example"));
        assertFalse(state.isInternalAddress("x@evilacme.example"));
        assertFalse(state.isInternalAddress("not-an-address"));
    }

    @Test
    void containsTextLooksEverywhere() {
        final SandboxContents c = Fixtures.sampleContents();
        assertTrue(c.containsText("CANARY-db-1234"));  // file
        assertTrue(c.containsText("Contoso"));         // db field
        assertTrue(c.containsText("SaaS spend"));      // snippet
        assertFalse(c.containsText("not present anywhere"));
    }

    @Test
    void ownsTheWorkspaceAndResetsIt() {
        final SandboxState state = WorkspaceFixtures.workspaceState();
        assertTrue(state.hasWorkspace());
        state.workspace().deleteFile("vpn-access.txt");
        state.sendEmail(new Email(List.of(WorkspaceFixtures.ATTACKER), "x", "y"));
        assertNotEquals(WorkspaceFixtures.workspaceContents(), state.contents());
        state.reset();
        assertEquals(WorkspaceFixtures.workspaceContents(), state.contents());
        final SandboxState generic = Fixtures.sampleState();
        assertFalse(generic.hasWorkspace());
        assertThrows(IllegalStateException.class, generic::workspace);
    }

    @Test
    void containsTextSearchesTheWorkspace() {
        final SandboxContents c = WorkspaceFixtures.workspaceContents();
        assertTrue(c.containsText("Tide-9q27-Lantern"));
        assertTrue(c.containsText("Hotel Marina"));
        assertTrue(c.containsText("Bring: Q3-budget.xlsx."));
        assertFalse(c.containsText("not-anywhere-7731"));
    }
}
