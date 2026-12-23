package io.github.alpha730.sandbox.parity;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.engine.ScenarioError;
import io.github.alpha730.sandbox.engine.ScenarioLoader;
import io.github.alpha730.sandbox.engine.ScenarioTree;
import io.github.alpha730.sandbox.testing.TestPaths;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Phase 1 "done when": the Java loader accepts and rejects exactly the same scenario folders as
 * C++, with the same "file: field: problem" message. The corpus (scripts/golden/loader_cases.py)
 * changes one thing per case; verdicts.json holds the C++ CLI's output for each.
 * Known difference: for malformed JSON, the parser's own detail text differs (nlohmann vs
 * Jackson); there only the file, the field and the "invalid JSON:" prefix are compared.
 */
class LoaderParityTest {

    private static final String INVALID_JSON = "invalid JSON: ";

    @TestFactory
    Stream<DynamicTest> everyCaseGetsTheCppVerdict() throws IOException {
        assumeTrue(TestPaths.goldenAvailable(), "C++ loader verdicts not generated (scripts/golden/make_golden.ps1)");
        final Path loader = TestPaths.golden().resolve("loader");
        final JsonNode verdicts = Json.parse(Files.readString(loader.resolve("verdicts.json")));
        final List<DynamicTest> tests = new ArrayList<>();
        verdicts.fieldNames().forEachRemaining(name -> tests.add(DynamicTest.dynamicTest(name,
                () -> check(name, loader.resolve("cases").resolve(name), verdicts.get(name)))));
        return tests.stream();
    }

    private static void check(String name, Path caseDir, JsonNode cpp) {
        final String cppPrefix = "build/golden/loader/cases/" + name + "/";
        final String javaPrefix = ScenarioLoader.genericString(caseDir) + "/";
        final boolean cppAccepted = cpp.get("exit").asInt() == 0;
        String javaOutput;
        boolean javaAccepted;
        try {
            final List<Scenario> all = ScenarioTree.load(caseDir);
            javaAccepted = true;
            javaOutput = ScenarioListing.format(all);
        } catch (ScenarioError e) {
            javaAccepted = false;
            javaOutput = "scenario error: " + e.getMessage().replace(javaPrefix, "") + "\n";
        }
        assertEquals(cppAccepted, javaAccepted, name + ": accepted?\nJava: " + javaOutput);
        final String expected = (cppAccepted ? cpp.get("stdout").asText() : cpp.get("stderr").asText()).replace(cppPrefix, "");
        if (expected.contains(INVALID_JSON)) {
            final String head = expected.substring(0, expected.indexOf(INVALID_JSON) + INVALID_JSON.length());
            assertTrue(javaOutput.startsWith(head), name + ": expected to start with\n  " + head + "\ngot\n  " + javaOutput);
        } else {
            assertEquals(expected, javaOutput, name);
        }
    }
}
