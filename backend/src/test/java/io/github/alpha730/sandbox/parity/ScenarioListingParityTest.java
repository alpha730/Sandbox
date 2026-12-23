package io.github.alpha730.sandbox.parity;

import io.github.alpha730.sandbox.engine.ScenarioTree;
import io.github.alpha730.sandbox.testing.TestPaths;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** The whole shared/scenarios tree loads, and lists exactly as {@code sandbox_cli list-scenarios}. */
class ScenarioListingParityTest {

    @Test
    void sharedScenariosListLikeCpp() throws IOException {
        assumeTrue(TestPaths.goldenAvailable(), "C++ listing not generated (scripts/golden/make_golden.ps1)");
        final String golden = Files.readString(TestPaths.golden().resolve("list-scenarios.txt"));
        final String expected = golden.substring(0, golden.lastIndexOf("exit "));
        assertEquals(expected, ScenarioListing.format(ScenarioTree.load(TestPaths.scenarios())));
        assertEquals("exit 0\n", golden.substring(golden.lastIndexOf("exit ")));
    }
}
