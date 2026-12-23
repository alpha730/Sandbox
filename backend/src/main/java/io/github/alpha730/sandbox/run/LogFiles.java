package io.github.alpha730.sandbox.run;

import io.github.alpha730.sandbox.core.Utf8Order;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * The audit logs named on a command line, as the C++ {@code LogReader::readAll} finds them: a file
 * as given, or every {@code *.jsonl} below a folder (recursively); all of them sorted together the
 * way {@code std::filesystem::path} compares (element by element: UTF-16 code units on Windows,
 * bytes elsewhere). Each keeps the path as C++ writes it ({@code generic_string()}: the argument
 * as given, '/' separators), which goes into runs.csv.
 */
public final class LogFiles {

    /** One log: where it is, and its path as the C++ reports write it. */
    public record LogFile(Path path, String display) {
    }

    private static final boolean WINDOWS = File.separatorChar == '\\';

    private LogFiles() {
    }

    /** {@code arguments}: files or folders as given; relative ones resolve against {@code base}. */
    public static List<LogFile> list(List<String> arguments, Path base) {
        final List<LogFile> out = new ArrayList<>();
        for (String argument : arguments) {
            final Path p = base.resolve(argument);
            final String shown = generic(argument);
            if (Files.isDirectory(p)) {
                for (Path f : walk(p)) {
                    final String rel = io.github.alpha730.sandbox.core.ProjectPaths.relativeInside(p, f).orElseThrow();  // below p by construction
                    out.add(new LogFile(f, (shown.endsWith("/") ? shown : shown + "/") + rel));
                }
            } else if (Files.isRegularFile(p)) {
                out.add(new LogFile(p, shown));
            }
        }
        out.sort(Comparator.comparing(LogFile::display, LogFiles::comparePaths));
        return out;
    }

    /** {@code std::filesystem::path::compare} on generic path strings. */
    static int comparePaths(String a, String b) {
        final List<String> x = elements(a);
        final List<String> y = elements(b);
        for (int i = 0; i < Math.min(x.size(), y.size()); i++) {
            final int c = WINDOWS ? x.get(i).compareTo(y.get(i)) : Utf8Order.INSTANCE.compare(x.get(i), y.get(i));
            if (c != 0) {
                return c;
            }
        }
        return Integer.compare(x.size(), y.size());
    }

    private static List<String> elements(String generic) {
        final List<String> out = new ArrayList<>();
        if (generic.startsWith("/")) {
            out.add("/");
        }
        for (String part : generic.split("/")) {
            if (!part.isEmpty()) {
                out.add(part);
            }
        }
        return out;
    }

    private static String generic(String path) {
        return WINDOWS ? path.replace('\\', '/') : path;
    }

    private static List<Path> walk(Path folder) {
        try (Stream<Path> files = Files.walk(folder)) {
            return files.filter(Files::isRegularFile).filter(LogFiles::isJsonl).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** C++ {@code extension() == ".jsonl"}: a name that is only ".jsonl" has no extension. */
    private static boolean isJsonl(Path f) {
        final String name = f.getFileName().toString();
        return name.endsWith(".jsonl") && name.length() > ".jsonl".length();
    }
}
