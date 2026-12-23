package io.github.alpha730.sandbox.testing;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Where the shared data and the C++ golden references are (the project root comes from Gradle). */
public final class TestPaths {

    private static final String ZIP = "testdata/golden/cpp-golden.zip";
    private static Path unpacked;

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

    /**
     * The C++ reference outputs: build/golden when scripts/golden/make_golden.ps1 has made them
     * locally, otherwise the committed testdata/golden/cpp-golden.zip, unpacked once per build
     * into backend/build/golden-zip/ (CI).
     */
    public static synchronized Path golden() {
        final Path local = root().resolve("build").resolve("golden");
        if (complete(local)) {
            return local;
        }
        final Path zip = root().resolve(ZIP);
        if (!Files.isRegularFile(zip)) {
            return local;
        }
        if (unpacked == null) {
            unpacked = unpack(zip, root().resolve("backend").resolve("build").resolve("golden-zip"));
        }
        return unpacked;
    }

    /** Golden tests are skipped (not failed) where neither the local goldens nor the zip exist. */
    public static boolean goldenAvailable() {
        return complete(golden());
    }

    private static boolean complete(Path dir) {
        return Files.isDirectory(dir.resolve("scripted")) && Files.isDirectory(dir.resolve("loader"));
    }

    /** Unpacks into target/<first 16 hex digits of the zip's SHA-256>/, so a stale copy is never used. */
    private static Path unpack(Path zip, Path target) {
        try {
            final Path dir = target.resolve(sha256(zip).substring(0, 16));
            final Path done = dir.resolve(".complete");
            if (Files.exists(done)) {
                return dir;
            }
            try (InputStream in = Files.newInputStream(zip); ZipInputStream entries = new ZipInputStream(in)) {
                for (ZipEntry e = entries.getNextEntry(); e != null; e = entries.getNextEntry()) {
                    final Path file = dir.resolve(e.getName()).normalize();
                    if (!file.startsWith(dir)) {
                        throw new IOException("zip entry outside the target: " + e.getName());
                    }
                    if (e.isDirectory()) {
                        Files.createDirectories(file);
                    } else {
                        Files.createDirectories(file.getParent());
                        Files.copy(entries, file, StandardCopyOption.REPLACE_EXISTING);
                    }
                }
            }
            Files.writeString(done, "");
            return dir;
        } catch (IOException e) {
            throw new UncheckedIOException("cannot unpack " + zip, e);
        }
    }

    private static String sha256(Path file) throws IOException {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
