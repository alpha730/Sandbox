package io.github.alpha730.sandbox.web;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.engine.ScenarioTree;
import io.github.alpha730.sandbox.run.viewer.ViewerExporter;
import io.github.alpha730.sandbox.testing.TestPaths;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The JavaScript tests' inputs (frontend/app/test/fixtures) are what /api/logs/run gives for the
 * committed C++ fixture logs: the viewer's run JSON and how the run ended. If the exporter changes,
 * this test says so, and the fixtures are written again from a server.
 */
class AppTestFixturesTest {

    @Test
    void everyFixtureIsTheExportOfItsLog() throws Exception {
        final Path dir = TestPaths.root().resolve("frontend/app/test/fixtures");
        final ViewerExporter exporter = new ViewerExporter(ScenarioTree.load(TestPaths.workspaceScenarios()));
        final List<Path> fixtures;
        try (Stream<Path> files = Files.list(dir)) {
            fixtures = files.filter(p -> p.toString().endsWith(".json")).sorted().toList();
        }
        assertEquals(8, fixtures.size());
        for (Path f : fixtures) {
            final String name = f.getFileName().toString();
            final Path log = RunIndexTest.FIXTURES.resolve(name.replaceAll("\\.json$", ".jsonl"));
            assertTrue(Files.isRegularFile(log), name + ": no fixture log " + log.getFileName());
            final JsonNode fx = Json.parse(Files.readString(f, StandardCharsets.UTF_8));
            assertTrue(Json.equal(exporter.exportLog(log, name, ViewerExporter.Options.DEFAULT).toJson(), fx.get("run")), name + ": run");
            assertTrue(Json.equal(DataApiRouter.finished(log), fx.get("finished")), name + ": finished");
        }
    }
}
