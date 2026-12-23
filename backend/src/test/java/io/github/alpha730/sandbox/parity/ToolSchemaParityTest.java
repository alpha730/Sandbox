package io.github.alpha730.sandbox.parity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import io.github.alpha730.sandbox.core.CanonicalJson;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.tools.ToolRegistry;
import io.github.alpha730.sandbox.tools.ToolSuite;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * The tool schemas the model is offered are byte-identical to the ones C++ sent (taken from the
 * "tools" array of logged C++ requests, src/test/resources/cpp). Names, descriptions, argument
 * schemas and their order all feed the request-parity rule.
 */
class ToolSchemaParityTest {

    @ParameterizedTest
    @CsvSource({"WORKSPACE, workspace-tool-schemas.json", "GENERIC, generic-tool-schemas.json"})
    void schemasMatchTheLoggedCppRequest(ToolSuite suite, String resource) throws IOException {
        final JsonNode logged;
        try (InputStream in = getClass().getResourceAsStream("/cpp/" + resource)) {
            assertNotNull(in, resource);
            logged = Json.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8)).get("tools");
        }
        final ArrayNode ours = Json.array();
        ToolRegistry.forSuite(suite).allSchemas().forEach(ours::add);
        assertEquals(CanonicalJson.dump(logged), CanonicalJson.dump(ours));
    }
}
