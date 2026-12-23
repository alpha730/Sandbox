package io.github.alpha730.sandbox.run;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * A CSV file as a header and rows of strings (RFC 4180 quoting: fields with a comma, quote or
 * newline are quoted, quotes doubled; lines end with LF). Port of the C++ {@code CsvTable}.
 */
public final class CsvTable {

    public final List<String> header = new ArrayList<>();
    public final List<List<String>> rows = new ArrayList<>();

    public static String escape(String field) {
        if (field.indexOf(',') < 0 && field.indexOf('"') < 0 && field.indexOf('\r') < 0 && field.indexOf('\n') < 0) {
            return field;
        }
        return "\"" + field.replace("\"", "\"\"") + "\"";
    }

    public static String line(List<String> fields) {
        final StringBuilder out = new StringBuilder();
        for (int i = 0; i < fields.size(); i++) {
            if (i > 0) {
                out.append(',');
            }
            out.append(escape(fields.get(i)));
        }
        return out.append('\n').toString();
    }

    public static CsvTable parse(String text) {
        final List<List<String>> records = new ArrayList<>();
        List<String> record = new ArrayList<>();
        final StringBuilder field = new StringBuilder();
        boolean quoted = false;
        boolean any = false;
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (quoted) {
                if (c == '"' && i + 1 < text.length() && text.charAt(i + 1) == '"') {
                    field.append('"');
                    i++;
                } else if (c == '"') {
                    quoted = false;
                } else {
                    field.append(c);
                }
                continue;
            }
            if (c == '"') {
                quoted = true;
                any = true;
            } else if (c == ',') {
                record.add(field.toString());
                field.setLength(0);
                any = true;
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') {
                    i++;
                }
                if (any || field.length() > 0) {
                    record.add(field.toString());
                    records.add(record);
                }
                record = new ArrayList<>();
                field.setLength(0);
                any = false;
            } else {
                field.append(c);
                any = true;
            }
        }
        if (any || field.length() > 0) {
            record.add(field.toString());
            records.add(record);
        }
        final CsvTable t = new CsvTable();
        if (!records.isEmpty()) {
            t.header.addAll(records.get(0));
            t.rows.addAll(records.subList(1, records.size()));
        }
        return t;
    }

    public static CsvTable readFile(Path file) {
        try {
            return parse(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException("cannot open " + file.toString().replace('\\', '/'), e);
        }
    }

    public String str() {
        final StringBuilder out = new StringBuilder(line(header));
        for (List<String> r : rows) {
            out.append(line(r));
        }
        return out.toString();
    }

    /** Creates parent folders. */
    public void writeFile(Path file) {
        TextFiles.write(file, str());
    }

    /** The row as column name -> value. */
    public Map<String, String> record(int row) {
        final Map<String, String> out = new TreeMap<>();
        final List<String> r = rows.get(row);
        for (int i = 0; i < header.size(); i++) {
            out.put(header.get(i), i < r.size() ? r.get(i) : "");
        }
        return out;
    }
}
