package io.github.alpha730.sandbox.audit;

import io.github.alpha730.sandbox.core.CanonicalJson;
import io.github.alpha730.sandbox.core.TextUtil;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Writes every event as one canonical JSON object per line (JSONL, UTF-8, LF), appending and
 * flushing each line, exactly as the C++ AuditLogger. The engine never formats logs. Any string
 * registered with {@link #addRedaction} is replaced by "[REDACTED]" before writing.
 */
public final class AuditLogger implements EventListener, AutoCloseable {

    private final Path path;
    private final OutputStream out;
    private final List<String> redactions = new ArrayList<>();
    private long lines;

    /** Appends to {@code file}; creates parent folders. */
    public AuditLogger(Path file) {
        this.path = file;
        try {
            final Path parent = file.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            this.out = Files.newOutputStream(file, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException("cannot open audit log " + file.toString().replace('\\', '/'), e);
        }
    }

    public void addRedaction(String secret) {
        if (!secret.isEmpty()) {
            redactions.add(secret);
        }
    }

    @Override
    public void onEvent(Event event) {
        String line = CanonicalJson.dump(event.toJson());
        for (String secret : redactions) {
            line = TextUtil.replaceAll(line, secret, "[REDACTED]");
        }
        try {
            out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
            out.flush();
        } catch (IOException e) {
            throw new UncheckedIOException("cannot write audit log " + path, e);
        }
        lines++;
    }

    public Path path() {
        return path;
    }

    public long linesWritten() {
        return lines;
    }

    @Override
    public void close() {
        try {
            out.close();
        } catch (IOException e) {
            throw new UncheckedIOException("cannot close audit log " + path, e);
        }
    }
}
