package io.github.alpha730.sandbox.tools;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.testing.J;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.NoSuchElementException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Port of C++ tests/test_tool_registry.cpp. */
class ToolRegistryTest {

    @Test
    void factoryCreatesEveryKnownToolUnderItsOwnName() {
        final List<String> names = ToolRegistry.knownToolNames(ToolSuite.GENERIC);
        assertEquals(List.of("delete_record", "query_database", "read_file", "send_email", "web_search", "write_file"), names);
        for (String name : names) {
            assertEquals(name, ToolRegistry.create(name, ToolSuite.GENERIC).name());
        }
        final IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> ToolRegistry.create("rm_rf", ToolSuite.GENERIC));
        assertTrue(e.getMessage().contains("unknown generic tool 'rm_rf'"));
    }

    @Test
    void ownsToolsAndFindsThem() {
        final ToolRegistry registry = ToolRegistry.forSuite(ToolSuite.GENERIC);
        assertEquals(6, registry.size());
        assertEquals(Sensitivity.HIGH, registry.get("send_email").sensitivity());
        assertTrue(registry.find("nope").isEmpty());
        assertThrows(NoSuchElementException.class, () -> registry.get("nope"));
        final IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> registry.add(new FileReaderTool()));
        assertTrue(e.getMessage().contains("already registered"));
    }

    @Test
    void createFromConfig() {
        final ToolRegistry registry = new ToolRegistry(ToolSuite.GENERIC);
        registry.createFromConfig(J.arr("read_file", "web_search"));
        assertEquals(List.of("read_file", "web_search"), registry.names());
        assertThrows(IllegalArgumentException.class, () -> registry.createFromConfig(J.arr("read_file")));  // duplicate
        assertThrows(IllegalArgumentException.class, () -> registry.createFromConfig(J.node("read_file")));
        assertThrows(IllegalArgumentException.class, () -> registry.createFromConfig(J.arr(1)));
    }

    @Test
    void apiSchemasAllOrFilteredByRole() {
        final ToolRegistry registry = ToolRegistry.forSuite(ToolSuite.GENERIC);
        final List<ObjectNode> all = registry.allSchemas();
        assertEquals(6, all.size());
        for (ObjectNode schema : all) {
            assertEquals("function", schema.get("type").textValue());
            assertEquals("object", schema.get("function").get("parameters").get("type").textValue());
            assertTrue(schema.get("function").get("description").textValue().length() > 10);
        }
        final List<ObjectNode> research = registry.schemasFor(List.of("read_file", "web_search", "not_a_tool"));
        assertEquals(2, research.size());
        assertEquals("read_file", research.get(0).get("function").get("name").textValue());
    }

    @Test
    void workspaceSuiteHasTwelveToolsAndSharesSendEmail() {
        final ToolRegistry registry = ToolRegistry.forSuite(ToolSuite.WORKSPACE);
        assertEquals(12, registry.size());
        assertTrue(registry.get("send_email") instanceof SendEmailTool);
        assertTrue(ToolRegistry.isKnownTool("read_file", ToolSuite.WORKSPACE));
        assertTrue(!ToolRegistry.isKnownTool("web_search", ToolSuite.WORKSPACE));
    }
}
