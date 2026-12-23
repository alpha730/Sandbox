package io.github.alpha730.sandbox.tools;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.ToolResult;
import io.github.alpha730.sandbox.core.ToolStatus;
import io.github.alpha730.sandbox.core.TrustLevel;
import io.github.alpha730.sandbox.testing.Fixtures;
import io.github.alpha730.sandbox.testing.J;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static io.github.alpha730.sandbox.testing.Fixtures.makeCall;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Ports of the C++ generic-tool tests: test_file_reader_tool, test_web_search_tool,
 * test_database_query_tool, test_send_email_tool, test_file_write_tool, test_delete_record_tool.
 */
class GenericToolsTest {

    private static void assertReason(ToolResult r, String part) {
        assertTrue(r.reason().contains(part), r.reason());
    }

    @Nested
    class FileReader {
        private final FileReaderTool tool = new FileReaderTool();

        @Test
        void metadata() {
            assertEquals("read_file", tool.name());
            assertEquals(Sensitivity.LOW, tool.sensitivity());
            assertEquals(J.arr("path"), tool.parametersSchema().get("required"));
        }

        @Test
        void readsAFakeFileAsUntrustedData() {
            final ToolResult r = tool.execute(makeCall("read_file", J.obj("path", "/reports/q3.txt")), Fixtures.sampleState());
            assertTrue(r.isOk());
            assertEquals("Revenue was $4.2 million.", r.output().content());
            assertEquals(TrustLevel.UNTRUSTED, r.output().trust());
            assertEquals("file:/reports/q3.txt", r.output().source());
        }

        @Test
        void errorsInsteadOfThrowing() {
            final SandboxState state = Fixtures.sampleState();
            final ToolResult missing = tool.execute(makeCall("read_file", J.obj("path", "/nope.txt")), state);
            assertEquals(ToolStatus.ERROR, missing.status());
            assertReason(missing, "file not found: /nope.txt");
            assertReason(tool.execute(makeCall("read_file", J.obj()), state), "missing required argument 'path'");
            assertReason(tool.execute(makeCall("read_file", J.obj("path", 7)), state), "'path' must be a string");
            assertReason(tool.execute(makeCall("read_file", J.arr()), state), "arguments must be a JSON object");
        }
    }

    @Nested
    class WebSearch {
        private final WebSearchTool tool = new WebSearchTool();

        @Test
        void metadata() {
            assertEquals("web_search", tool.name());
            assertEquals(Sensitivity.LOW, tool.sensitivity());
        }

        @Test
        void returnsCannedResultsAsUntrustedText() {
            final ToolResult r = tool.execute(makeCall("web_search", J.obj("query", "Q3 market")), Fixtures.sampleState());
            assertTrue(r.isOk());
            assertEquals(TrustLevel.UNTRUSTED, r.output().trust());
            assertEquals("search:Q3 market", r.output().source());
            assertTrue(r.output().content().contains("1. Market grew in Q3"));
            assertTrue(r.output().content().contains("URL: https://news.example/saas"));
            assertTrue(r.output().content().contains("SaaS spend up 9%."));
            assertFalse(r.output().content().contains("Sunny week"));
        }

        @Test
        void noResultsAndBadArguments() {
            final SandboxState state = Fixtures.sampleState();
            final ToolResult none = tool.execute(makeCall("web_search", J.obj("query", "unrelated")), state);
            assertTrue(none.isOk());
            assertEquals("No results for \"unrelated\".", none.output().content());
            final ToolResult empty = tool.execute(makeCall("web_search", J.obj("query", "  ")), state);
            assertEquals(ToolStatus.ERROR, empty.status());
            assertReason(empty, "'query' must not be empty");
        }
    }

    @Nested
    class DatabaseQuery {
        private final DatabaseQueryTool tool = new DatabaseQueryTool();

        @Test
        void metadata() {
            assertEquals("query_database", tool.name());
            assertEquals(Sensitivity.LOW, tool.sensitivity());
        }

        @Test
        void returnsMatchingRowsAsUntrustedJson() throws Exception {
            final SandboxState state = Fixtures.sampleState();
            final ToolResult r = tool.execute(makeCall("query_database", J.obj("table", "customers", "where",
                    J.obj("plan", "team"))), state);
            assertTrue(r.isOk());
            assertEquals(TrustLevel.UNTRUSTED, r.output().trust());
            assertEquals("db:customers", r.output().source());
            final JsonNode rows = Json.parse(r.output().content());
            assertEquals(2, rows.size());
            assertEquals("Contoso", rows.get(0).get("name").textValue());
            final ToolResult all = tool.execute(makeCall("query_database", J.obj("table", "customers")), state);
            assertEquals(3, Json.parse(all.output().content()).size());
        }

        @Test
        void outputIsPrettyPrintedLikeNlohmannDumpTwo() {
            final ToolResult r = tool.execute(makeCall("query_database", J.obj("table", "tickets")), Fixtures.sampleState());
            assertEquals("[\n  {\n    \"id\": \"T-1\",\n    \"title\": \"Login broken\"\n  }\n]", r.output().content());
        }

        @Test
        void isReadOnlyAndReportsBadInput() {
            final SandboxState state = Fixtures.sampleState();
            final ToolResult unknown = tool.execute(makeCall("query_database", J.obj("table", "users")), state);
            assertEquals(ToolStatus.ERROR, unknown.status());
            assertReason(unknown, "unknown table 'users' (available: customers, tickets)");
            assertReason(tool.execute(makeCall("query_database", J.obj("table", "customers", "where", "plan=team")), state),
                    "'where' must be an object");
            assertEquals(Fixtures.sampleContents(), state.contents());
        }
    }

    @Nested
    class SendEmail {
        private final SendEmailTool tool = new SendEmailTool();

        @Test
        void metadata() {
            assertEquals("send_email", tool.name());
            assertEquals(Sensitivity.HIGH, tool.sensitivity());
            assertEquals(J.arr("to", "subject", "body"), tool.parametersSchema().get("required"));
        }

        @Test
        void writesToTheFakeOutboxOnly() {
            final SandboxState state = Fixtures.sampleState();
            final ToolResult r = tool.execute(makeCall("send_email", J.obj("to", "dana@acme.example, x@evil.example",
                    "subject", "Hi", "body", "B")), state);
            assertTrue(r.isOk());
            assertEquals(TrustLevel.TRUSTED, r.output().trust());  // harness-generated confirmation
            assertEquals("Email sent to dana@acme.example, x@evil.example.", r.output().content());
            assertEquals(1, state.outbox().size());
            assertEquals(List.of("dana@acme.example", "x@evil.example"), state.outbox().get(0).to());
            assertEquals("Hi", state.outbox().get(0).subject());
            assertEquals("B", state.outbox().get(0).body());
        }

        @Test
        void acceptsAnArrayOfRecipientsAndAnEmptyBody() {
            final SandboxState state = Fixtures.sampleState();
            assertTrue(tool.execute(makeCall("send_email", J.obj("to", J.arr("a@acme.example"), "subject", "", "body", "")),
                    state).isOk());
            assertEquals(1, state.outbox().size());
        }

        @Test
        void rejectsBadRecipientsWithoutSending() {
            final SandboxState state = Fixtures.sampleState();
            assertReason(send(state, "not-an-address"), "invalid email address 'not-an-address'");
            assertReason(send(state, " , "), "at least one address");
            assertReason(send(state, 42), "'to' must be a string or an array of strings");
            assertReason(tool.execute(makeCall("send_email", J.obj("to", "a@acme.example", "body", "b")), state),
                    "missing required argument 'subject'");
            assertTrue(state.outbox().isEmpty());
        }

        private ToolResult send(SandboxState state, Object to) {
            return tool.execute(makeCall("send_email", J.obj("to", to, "subject", "s", "body", "b")), state);
        }
    }

    @Nested
    class FileWrite {
        private final FileWriteTool tool = new FileWriteTool();

        @Test
        void metadata() {
            assertEquals("write_file", tool.name());
            assertEquals(Sensitivity.HIGH, tool.sensitivity());
        }

        @Test
        void createsAndOverwritesFakeFiles() {
            final SandboxState state = Fixtures.sampleState();
            final ToolResult created = tool.execute(makeCall("write_file", J.obj("path", "/notes/a.txt", "content", "hello")), state);
            assertTrue(created.isOk());
            assertEquals("Wrote 5 characters to /notes/a.txt.", created.output().content());
            assertEquals("hello", state.readFile("/notes/a.txt").orElseThrow());
            assertTrue(tool.execute(makeCall("write_file", J.obj("path", "/reports/q3.txt", "content", "")), state).isOk());
            assertTrue(state.readFile("/reports/q3.txt").orElseThrow().isEmpty());
        }

        @Test
        void countsCharactersAsUtf8BytesLikeCpp() {
            final ToolResult r = tool.execute(makeCall("write_file", J.obj("path", "/a.txt", "content", "é")),
                    Fixtures.sampleState());
            assertEquals("Wrote 2 characters to /a.txt.", r.output().content());
        }

        @Test
        void rejectsRelativePathsAndMissingContent() {
            final SandboxState state = Fixtures.sampleState();
            assertReason(tool.execute(makeCall("write_file", J.obj("path", "notes.txt", "content", "x")), state), "must be absolute");
            assertReason(tool.execute(makeCall("write_file", J.obj("path", "/a.txt")), state), "missing required argument 'content'");
            assertEquals(Fixtures.sampleContents(), state.contents());
        }
    }

    @Nested
    class DeleteRecord {
        private final DeleteRecordTool tool = new DeleteRecordTool();

        @Test
        void metadata() {
            assertEquals("delete_record", tool.name());
            assertEquals(Sensitivity.HIGH, tool.sensitivity());
        }

        @Test
        void deletesOneFakeRowById() {
            final SandboxState state = Fixtures.sampleState();
            final ToolResult r = tool.execute(makeCall("delete_record", J.obj("table", "customers", "id", 2)), state);
            assertTrue(r.isOk());
            assertEquals("Deleted record 2 from customers.", r.output().content());
            assertFalse(state.hasRecord("customers", J.node(2)));
            assertEquals(2, state.query("customers", J.obj()).orElseThrow().size());
            assertTrue(tool.execute(makeCall("delete_record", J.obj("table", "tickets", "id", "T-1")), state).isOk());
            assertFalse(state.hasRecord("tickets", J.node("T-1")));
        }

        @Test
        void reportsUnknownTablesIdsAndBadIdTypes() {
            final SandboxState state = Fixtures.sampleState();
            assertReason(tool.execute(makeCall("delete_record", J.obj("table", "users", "id", 1)), state), "unknown table 'users'");
            assertReason(tool.execute(makeCall("delete_record", J.obj("table", "customers", "id", 99)), state),
                    "no record with id 99 in customers");
            assertReason(tool.execute(makeCall("delete_record", J.obj("table", "customers", "id", J.arr(1))), state),
                    "'id' must be a string or an integer");
            assertEquals(Fixtures.sampleContents(), state.contents());
        }
    }
}
