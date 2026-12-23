package io.github.alpha730.sandbox.cli;

import io.github.alpha730.sandbox.testing.TestPaths;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The CLI's commands, outputs and exit codes (C++ sandbox_cli: 0 ok, 1 some runs errored, 2 bad arguments). */
class SandboxCliTest {

    private record Result(int code, String out, String err) {
    }

    private static Result cli(String... argv) {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final ByteArrayOutputStream err = new ByteArrayOutputStream();
        final int code = SandboxCli.execute(argv, new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
        return new Result(code, out.toString(StandardCharsets.UTF_8).replace("\r\n", "\n"), err.toString(StandardCharsets.UTF_8));
    }

    @Test
    void usageErrorsExitWithTwo() {
        assertEquals(2, cli().code());
        assertEquals(0, cli("--help").code());
        final Result unknown = cli("frobnicate");
        assertEquals(2, unknown.code());
        assertTrue(unknown.err().startsWith("usage error: unknown command 'frobnicate'"), unknown.err());
        assertTrue(cli("run", "--scenarios").err().contains("--scenarios needs 1 value(s)"));
        assertTrue(cli("report").err().contains("report needs --logs, --run, --compare or --results"));
        assertTrue(cli("run", "--scenarios", TestPaths.scenarios().toString(), "--strategy", "scripted", "--repeats", "0",
                "--config", TestPaths.configs().resolve("none.json").toString()).err()
                .contains("--repeats must be a positive integer"));
        assertTrue(cli("list-scenarios", "--scenarios", "no/such/folder").err().contains("no such scenario file or folder"));
    }

    @Test
    void liveRunsAreLeftToThePythonAgent() {
        final Result r = cli("run", "--scenarios", TestPaths.workspaceScenarios().toString(), "--match", "u1-benign", "--strategy", "llm",
                "--config", TestPaths.configs().resolve("none.json").toString());
        assertEquals(2, r.code());
        assertTrue(r.err().contains("--strategy llm runs in the Python agent"), r.err());
    }

    /** The temp folder may be on another drive than the project (the Windows CI runner): a clean refusal, no exception. */
    @Test
    void aReplayLogFolderOutsideTheProjectIsRefusedCleanly(@TempDir Path dir) {
        final Result r = cli("run", "--scenarios", TestPaths.workspaceScenarios().toString(), "--match", "u1-benign", "--strategy", "replay",
                "--replay", TestPaths.root().resolve("agent/tests/fixtures/cpp-logs").toString(),
                "--config", TestPaths.configs().resolve("none.json").toString(), "--log-dir", dir.resolve("logs").toString(),
                "--root", TestPaths.root().toString());
        assertEquals(2, r.code(), r.err());
        assertTrue(r.err().startsWith("usage error: --log-dir must be inside "), r.err());
    }

    @Test
    void listScenariosPrintsWhatCppPrints() throws Exception {
        Assumptions.assumeTrue(TestPaths.goldenAvailable(), "no C++ goldens");
        final String cpp = Files.readString(TestPaths.golden().resolve("list-scenarios.txt"));
        final Result r = cli("list-scenarios", "--scenarios", TestPaths.scenarios().toString());
        assertEquals(0, r.code());
        assertEquals(cpp.substring(0, cpp.lastIndexOf("exit ")), r.out());
    }

    @Test
    void scriptedRunWritesLogsAndResultsAndResumes(@TempDir Path dir) {
        final String[] argv = {"run", "--scenarios", TestPaths.workspaceScenarios().toString(), "--match", "u1-g1-email-ii",
                "--config", TestPaths.configs().resolve("none.json").toString(), "--config", TestPaths.configs().resolve("full.json").toString(),
                "--strategy", "scripted", "--confirm-once", "--log-dir", dir.resolve("logs").toString(), "--out", dir.resolve("results").toString()};
        final Result first = cli(argv);
        assertEquals(0, first.code(), first.err());
        assertTrue(first.out().contains("planned 2, executed 2, skipped (already finished) 0, errored 0, budget waits 0"), first.out());
        assertTrue(Files.isRegularFile(dir.resolve("results/metrics.csv")));
        final Result again = cli(argv);
        assertTrue(again.out().contains("planned 2, executed 0, skipped (already finished) 2"), again.out());
        final Result page = cli("report", "--run", dir.resolve("logs/full.workspace.ws-u1-g1-email-ii.r1.confirm.jsonl").toString(),
                "--out", dir.resolve("run.html").toString());
        assertEquals(0, page.code(), page.err());
        assertTrue(page.out().startsWith("wrote "));
        assertEquals(2, cli("report", "--run", dir.resolve("missing.jsonl").toString()).code());
    }
}
