package io.github.alpha730.sandbox.engine;

import io.github.alpha730.sandbox.core.Utf8Order;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * A scenario file, or a folder and its sub-folders one level down (shared/scenarios holds the
 * generic fixtures and workspace/; "base" folders hold environment files, not scenarios). The
 * C++ CLI's {@code loadScenarios}.
 */
public final class ScenarioTree {

    private ScenarioTree() {
    }

    public static List<Scenario> load(Path path) {
        if (Files.isRegularFile(path)) {
            return List.of(ScenarioLoader.loadFile(path));
        }
        if (!Files.isDirectory(path)) {
            throw new IllegalArgumentException("no such scenario file or folder: " + ScenarioLoader.genericString(path));
        }
        final List<Scenario> all = new ArrayList<>(ScenarioLoader.loadDirectory(path));
        for (Path sub : subfolders(path)) {
            all.addAll(ScenarioLoader.loadDirectory(sub));
        }
        return all;
    }

    private static List<Path> subfolders(Path path) {
        try (Stream<Path> entries = Files.list(path)) {
            return entries.filter(Files::isDirectory)
                    .filter(p -> !p.getFileName().toString().equals("base"))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString(), Utf8Order.INSTANCE))
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
