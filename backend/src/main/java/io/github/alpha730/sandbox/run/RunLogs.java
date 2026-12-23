package io.github.alpha730.sandbox.run;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.Json;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The C++ resume rules for a run's log file: a log whose last RunFinished is not errored is
 * finished (C++ {@code LogReader::isFinished}) and is skipped; any other existing log is moved
 * aside as {@code <file>.partial-N} before the run starts again (C++ {@code ExperimentRunner::moveAside}).
 */
public final class RunLogs {

    private RunLogs() {
    }

    public static boolean isFinished(Path log) {
        if (!Files.isRegularFile(log)) {
            return false;
        }
        JsonNode last = null;
        try {
            for (String line : new String(Files.readAllBytes(log), StandardCharsets.UTF_8).split("\n")) {
                try {
                    final JsonNode e = Json.parse(line);
                    if (e.path("type").asText("").equals("RunFinished") && e.path("data").isObject()) {
                        last = e.get("data");
                    }
                } catch (IOException malformed) {
                    // a torn last line: not a RunFinished
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return last != null && !last.path("errored").asBoolean(false);
    }

    /** Renames an existing log to the first free {@code .partial-N}; returns the new name, if any. */
    public static Path moveAside(Path log) {
        if (!Files.exists(log)) {
            return null;
        }
        for (int n = 1;; n++) {
            final Path target = log.resolveSibling(log.getFileName() + ".partial-" + n);
            if (!Files.exists(target)) {
                try {
                    Files.move(log, target);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
                return target;
            }
        }
    }
}
