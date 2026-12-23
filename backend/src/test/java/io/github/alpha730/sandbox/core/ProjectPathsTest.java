package io.github.alpha730.sandbox.core;

import io.github.alpha730.sandbox.gateway.GatewayPathsProbe;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.net.URI;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The inside-the-project check never throws, whatever the other path is: Path.relativize throws
 * for paths on different roots (the Windows CI runner: checkout on D:, temp folders on C:), so a
 * path on another drive or file system must simply count as outside.
 */
class ProjectPathsTest {

    @Test
    void insideOutsideAndTheBaseItself(@TempDir Path tmp) {
        final Path base = tmp.resolve("project");
        assertTrue(ProjectPaths.isInside(base, base.resolve("logs/ui/run.jsonl")));
        assertEquals(Optional.of("logs/ui/run.jsonl"), ProjectPaths.relativeInside(base, base.resolve("logs").resolve("ui").resolve("run.jsonl")));
        assertEquals(Optional.of(""), ProjectPaths.relativeInside(base, base));
        assertFalse(ProjectPaths.isInside(base, tmp.resolve("elsewhere")));
        assertFalse(ProjectPaths.isInside(base, base.resolve("../project-other/x")));  // a sibling with the same prefix
        assertFalse(ProjectPaths.isInside(base, base.resolve("logs/../../escape")));
        assertEquals(tmp.resolve("elsewhere").toAbsolutePath().normalize().toString().replace('\\', '/'),
                ProjectPaths.display(base, tmp.resolve("elsewhere")));
    }

    /** Another root, simulated on every OS: a path of another file system (a zip file system, part of the JDK). */
    @Test
    void aPathOnAnotherRootIsOutsideAndNeverThrows(@TempDir Path tmp) throws Exception {
        final URI zip = URI.create("jar:" + tmp.resolve("other-root.zip").toUri());
        try (FileSystem other = FileSystems.newFileSystem(zip, Map.of("create", "true"))) {
            final Path foreign = other.getPath("/logs/ui/run.jsonl");
            assertFalse(ProjectPaths.isInside(tmp, foreign));
            assertEquals(Optional.empty(), ProjectPaths.relativeInside(tmp, foreign));
            assertEquals("/logs/ui/run.jsonl", ProjectPaths.display(tmp, foreign));
            assertFalse(ProjectPaths.isInside(foreign, tmp));
        }
    }

    /** The CI case itself: drive letters on Windows (checkout on D:, temp on C:). */
    @Test
    void aPathOnAnotherDriveIsOutside() {
        assumeTrue(File.separatorChar == '\\', "drive letters exist only on Windows");
        final Path project = Path.of("D:\\a\\SandboxJP");
        final Path temp = Path.of("C:\\Users\\runner\\AppData\\Local\\Temp\\junit123\\ui");
        assertFalse(ProjectPaths.isInside(project, temp));
        assertEquals(Optional.empty(), ProjectPaths.relativeInside(project, temp));
        assertEquals("C:/Users/runner/AppData/Local/Temp/junit123/ui", ProjectPaths.display(project, temp));
        assertTrue(ProjectPaths.isInside(Path.of("d:\\a\\sandboxjp"), Path.of("D:\\a\\SandboxJP\\logs")));  // case-insensitive, as Windows
        assertEquals(400, GatewayPathsProbe.insideStatus(project, "C:\\Users\\runner\\logs"));
        assertEquals(400, GatewayPathsProbe.insideStatus(project, "..\\..\\elsewhere"));
        assertEquals(200, GatewayPathsProbe.insideStatus(project, "logs\\ui"));
    }

    @Test
    void theGatewayRefusesAPathOutsideTheProjectWithA400(@TempDir Path tmp) {
        assertEquals(400, GatewayPathsProbe.insideStatus(tmp.resolve("project"), "../elsewhere"));
        assertEquals(400, GatewayPathsProbe.insideStatus(tmp.resolve("project"), tmp.resolve("elsewhere").toString()));
        assertEquals(200, GatewayPathsProbe.insideStatus(tmp.resolve("project"), "logs/ui"));
    }
}
