package io.github.alpha730.sandbox.run;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Writes a report file as the C++ CLI does: parent folders created, the bytes as given (UTF-8, LF). */
public final class TextFiles {

    private TextFiles() {
    }

    public static void write(Path file, String text) {
        write(file, Utf8Bytes.encode(text));
    }

    public static void write(Path file, byte[] bytes) {
        try {
            final Path parent = file.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.write(file, bytes);
        } catch (IOException e) {
            throw new UncheckedIOException("cannot write " + file.toString().replace('\\', '/'), e);
        }
    }
}
