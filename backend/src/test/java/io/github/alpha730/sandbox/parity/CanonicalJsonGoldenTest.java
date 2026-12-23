package io.github.alpha730.sandbox.parity;

import io.github.alpha730.sandbox.core.CanonicalJson;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.testing.LogDiff;
import io.github.alpha730.sandbox.testing.TestPaths;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Every line C++ wrote (nlohmann dump) is reproduced byte for byte by parsing it and writing it
 * again with {@link CanonicalJson}: key order, escapes and number formats (design §6.3).
 */
class CanonicalJsonGoldenTest {

    @Test
    void everyGoldenLogLineRoundTripsByteForByte() throws IOException {
        assumeTrue(TestPaths.goldenAvailable(), "C++ golden logs not generated (scripts/golden/make_golden.ps1)");
        int lines = 0;
        try (Stream<Path> logs = Files.walk(TestPaths.golden().resolve("scripted"))) {
            for (Path log : logs.filter(p -> p.toString().endsWith(".jsonl")).toList()) {
                final List<String> content = LogDiff.readLines(log);
                for (int i = 0; i < content.size(); i++) {
                    final String line = content.get(i);
                    assertEquals(line, CanonicalJson.dump(Json.parse(line)), log.getFileName() + " line " + (i + 1));
                    lines++;
                }
            }
        }
        assumeTrue(lines > 0, "no golden lines found");
    }
}
