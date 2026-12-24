package io.github.alpha730.sandbox.cli;

import io.github.alpha730.sandbox.web.LogSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The web app's log folders: --runs-dir (this project's, default logs/), --cpp-runs-dir (the C++ project's), --no-cpp-runs. */
class ServeCommandTest {

    private static List<String> sources(Path root, String... argv) {
        final String[] all = new String[argv.length + 1];
        all[0] = "serve";
        System.arraycopy(argv, 0, all, 1, argv.length);
        return ServeCommand.runSources(new Args(all), root).stream()
                .map(s -> s.origin() + " " + s.root().toString().replace('\\', '/')).toList();
    }

    @Test
    void theDefaultIsThisProjectsLogsAndGivenFoldersReplaceIt(@TempDir Path root) {
        assertEquals(List.of("jp " + root.resolve("logs").toString().replace('\\', '/')), sources(root, "--no-cpp-runs"));
        assertEquals(List.of("jp a", "jp b", "cpp c"), sources(root, "--runs-dir", "a", "--runs-dir", "b", "--cpp-runs-dir", "c"));
        assertEquals(List.of("jp a"), sources(root, "--runs-dir", "a", "--no-cpp-runs", "--cpp-runs-dir", "c"));
    }

    @Test
    void noCppRunsIsASwitch(@TempDir Path root) {
        final List<LogSource> s = ServeCommand.runSources(new Args(new String[]{"serve", "--no-cpp-runs", "--runs-dir", "x"}), root);
        assertEquals(1, s.size());
        assertEquals("x", s.get(0).name());
    }
}
