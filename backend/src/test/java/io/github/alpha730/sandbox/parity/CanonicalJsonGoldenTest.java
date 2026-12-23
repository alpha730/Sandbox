package io.github.alpha730.sandbox.parity;

import io.github.alpha730.sandbox.core.CanonicalJson;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.testing.LogDiff;
import io.github.alpha730.sandbox.testing.TestPaths;
import org.junit.jupiter.api.Test;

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
 * Every line C++ wrote (nlohmann dump) is reproduced byte for byte by parsing it and writing it
 * again with {@link CanonicalJson}: key order, escapes and number formats (design §6.3). The corpus:
 * the golden scripted grid and replay logs, the 11 C++ live recordings, the agent's C++ fixture logs,
 * and every folder in SANDBOX_CPP_LOGS (path-separated) when set, e.g. C:\Sandbox\logs. The live
 * logs hold Groq's floats (timings), where nlohmann's Grisu2 digits are not always the shortest.
 */
class CanonicalJsonGoldenTest {

    private static List<Path> corpus() throws IOException {
        final List<Path> folders = new ArrayList<>(List.of(TestPaths.golden().resolve("scripted"), TestPaths.golden().resolve("replay"),
                TestPaths.root().resolve("agent").resolve("tests").resolve("fixtures").resolve("cpp-logs")));
        final String extra = System.getenv("SANDBOX_CPP_LOGS");
        if (extra != null && !extra.isBlank()) {
            for (String p : extra.split(java.io.File.pathSeparator)) {
                folders.add(Path.of(p));
            }
        }
        final List<Path> logs = new ArrayList<>();
        for (Path folder : folders) {
            if (Files.isDirectory(folder)) {
                try (Stream<Path> walk = Files.walk(folder)) {
                    logs.addAll(walk.filter(p -> p.toString().endsWith(".jsonl")).sorted().toList());
                }
            }
        }
        return logs;
    }

    @Test
    void everyCppLogLineRoundTripsByteForByte() throws IOException {
        assumeTrue(TestPaths.goldenAvailable(), "C++ golden logs not generated (scripts/golden/make_golden.ps1)");
        int lines = 0;
        for (Path log : corpus()) {
            final List<String> content = LogDiff.readLines(log);
            for (int i = 0; i < content.size(); i++) {
                final String line = content.get(i);
                assertEquals(line, CanonicalJson.dump(Json.parse(line)), log.getFileName() + " line " + (i + 1));
                lines++;
            }
        }
        assertTrue(lines > 30000, "golden lines: " + lines);
    }

    @Test
    void doublesAreWrittenWithNlohmannsGrisu2Digits() throws IOException {
        assertEquals("[0.19483324899999999,0.1,5.4,1e-05,1e+15,0.30000000000000004,123.0,2.5e-10,1.7976931348623157e+308,5e-324,-0.0]",
                CanonicalJson.dump(Json.parse("[0.194833249,0.1,5.4,1e-05,1e15,0.30000000000000004,123.0,2.5e-10,1.7976931348623157e308,"
                        + "5e-324,-0.0]")));
    }
}
