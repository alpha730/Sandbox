package io.github.alpha730.sandbox.testing;

import java.nio.file.Files;
import java.nio.file.Path;

/** Where the shared data and the C++ golden references are (the project root comes from Gradle). */
public final class TestPaths {

    private TestPaths() {
    }

    /** C:\SandboxJP (the folder that holds backend/, shared/, build/golden/). */
    public static Path root() {
        final String configured = System.getProperty("sandbox.root");
        return configured != null ? Path.of(configured) : Path.of("..").toAbsolutePath().normalize();
    }

    public static Path scenarios() {
        return root().resolve("shared").resolve("scenarios");
    }

    public static Path workspaceScenarios() {
        return scenarios().resolve("workspace");
    }

    public static Path configs() {
        return root().resolve("shared").resolve("configs");
    }

    /** build/golden: C++ reference outputs made by scripts/golden/make_golden.ps1 (gitignored). */
    public static Path golden() {
        return root().resolve("build").resolve("golden");
    }

    /** Golden tests are skipped (not failed) where the C++ references were not generated, e.g. in CI. */
    public static boolean goldenAvailable() {
        return Files.isDirectory(golden().resolve("scripted")) && Files.isDirectory(golden().resolve("loader"));
    }
}
