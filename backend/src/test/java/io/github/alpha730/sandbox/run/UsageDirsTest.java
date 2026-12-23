package io.github.alpha730.sandbox.run;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UsageDirsTest {

    @Test
    void defaultsToOwnLogsPlusTheCppLogsWhenThatFolderExists(@TempDir Path tmp) {
        final UsageDirs d = UsageDirs.resolve(List.of(), tmp.resolve("logs"), null);
        assertEquals(tmp.resolve("logs").toAbsolutePath().normalize(), d.read().get(0));
        final Path cpp = UsageDirs.DEFAULT_EXTRA.toAbsolutePath().normalize();
        if (Files.isDirectory(cpp)) {
            assertEquals(List.of(tmp.resolve("logs").toAbsolutePath().normalize(), cpp), d.read());
            assertTrue(d.skipped().isEmpty());
        } else {
            assertEquals(1, d.read().size());
            assertEquals(List.of(cpp), d.skipped());
        }
    }

    @Test
    void missingExtraFoldersAreSkippedNotRead(@TempDir Path tmp) throws Exception {
        final Path present = Files.createDirectory(tmp.resolve("present"));
        final Path missing = tmp.resolve("missing");
        final UsageDirs d = UsageDirs.resolve(List.of(tmp.resolve("own")), tmp.resolve("unused"), List.of(present, missing));
        assertEquals(List.of(tmp.resolve("own").toAbsolutePath().normalize(), present.toAbsolutePath().normalize()), d.read());
        assertEquals(List.of(missing.toAbsolutePath().normalize()), d.skipped());
    }

    @Test
    void anEmptyExtraListReadsOnlyTheOwnFolders(@TempDir Path tmp) {
        final UsageDirs d = UsageDirs.resolve(List.of(tmp), tmp.resolve("unused"), List.of());
        assertEquals(List.of(tmp.toAbsolutePath().normalize()), d.read());
        assertTrue(d.skipped().isEmpty());
    }

    @Test
    void aFolderNamedTwiceIsReadOnce(@TempDir Path tmp) {
        final UsageDirs d = UsageDirs.resolve(List.of(tmp), tmp.resolve("unused"), List.of(tmp));
        assertEquals(List.of(tmp.toAbsolutePath().normalize()), d.read());
    }
}
