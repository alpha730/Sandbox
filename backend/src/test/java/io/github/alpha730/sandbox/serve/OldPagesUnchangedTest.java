package io.github.alpha730.sandbox.serve;

import io.github.alpha730.sandbox.testing.TestPaths;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * frontend/viewer.html and frontend/live.html stay as they were at v1.0 (the copies of the C++ pages,
 * parity outputs of phase 5; docs/frontend-design.md): the new web app never edits them, and the
 * jar serves them byte for byte (the panel at /live.html, the viewer template of `sandbox viewer`).
 */
class OldPagesUnchangedTest {

    private static final String LIVE_SHA256 = "2c25607556e10d755c2a847ad2452c28798f23802b17ee5e1dc989415e8c0b8e";
    private static final String VIEWER_SHA256 = "46b5c81e46cac8304016d26d50f31f2b8acb0c9591daac48c0b7963a0034af1e";

    private static String sha256(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    @Test
    void theTwoPagesAreTheV10FilesAndTheJarServesThemUnchanged() throws Exception {
        for (String[] page : new String[][]{{"live.html", LIVE_SHA256}, {"viewer.html", VIEWER_SHA256}}) {
            final byte[] file = Files.readAllBytes(TestPaths.root().resolve("frontend").resolve(page[0]));
            assertEquals(page[1], sha256(file), "frontend/" + page[0] + " changed since v1.0");
            try (InputStream in = OldPagesUnchangedTest.class.getResourceAsStream("/frontend/" + page[0])) {
                assertNotNull(in, "the jar has no /frontend/" + page[0]);
                assertArrayEquals(file, in.readAllBytes(), "the jar's /frontend/" + page[0]);
            }
        }
    }
}
