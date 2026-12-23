package io.github.alpha730.sandbox.run.viewer;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.engine.Scenario;
import io.github.alpha730.sandbox.run.TextFiles;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code viewer}: builds a ViewerDocument from audit logs (or the showcase preset) and writes the
 * Agent Run Viewer as one self-contained HTML file. Port of the C++ {@code ViewerCommand}.
 */
public final class ViewerCommand {

    /** What to show; log names are as given (relative to the working folder). */
    public static final class Request {
        public final List<String> logs = new ArrayList<>();
        public final Map<String, String> titles = new LinkedHashMap<>();
        public final Map<String, String> stories = new LinkedHashMap<>();
        public final List<String[]> pairs = new ArrayList<>();
        public String preset = "";
        public Path root = Path.of(".");
        public Path metricsCsv;
        public Path replayMatrixCsv;
        public Path templateFile;
        public Path out = Path.of("results/viewer/index.html");
        /** Where relative --log paths resolve (the working folder by default). */
        public Path base = Path.of("");

        /** "<log>=<text>"; IllegalArgumentException when malformed. */
        public void addTitle(String assignment) {
            final String[] kv = split(assignment, '=', "--title");
            titles.putIfAbsent(kv[0], kv[1]);
        }

        public void addStory(String assignment) {
            final String[] kv = split(assignment, '=', "--story");
            stories.putIfAbsent(kv[0], kv[1]);
        }

        /** "<logA>,<logB>". */
        public void addPair(String pair) {
            pairs.add(split(pair, ',', "--pair"));
        }
    }

    /** Runs, groups, cards and bytes written. */
    public record Summary(int runs, int groups, int cards, long bytes) {
    }

    private ViewerCommand() {
    }

    private static String[] split(String text, char separator, String what) {
        final int at = text.indexOf(separator);
        if (at <= 0 || at + 1 == text.length()) {
            throw new IllegalArgumentException(what + " must look like " + (separator == '=' ? "<log>=<text>" : "<logA>,<logB>")
                    + ", got '" + text + "'");
        }
        return new String[] {text.substring(0, at), text.substring(at + 1)};
    }

    /** IllegalArgumentException for a bad request; IllegalStateException / UncheckedIOException for unreadable files. */
    public static Summary execute(Request request, List<Scenario> scenarios) {
        final ViewerDocument doc = document(request, scenarios);
        String template = ViewerPage.builtInTemplate();
        if (request.templateFile != null) {
            try {
                template = new String(Files.readAllBytes(request.templateFile), StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException("cannot read template " + request.templateFile.toString().replace('\\', '/'), e);
            }
        }
        final ObjectNode data = doc.toJson();
        final String html = ViewerPage.render(template, data);
        final byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
        TextFiles.write(request.out, bytes);
        return new Summary(doc.runs().size(), doc.groups().size(), data.get("cards").size(), bytes.length);
    }

    public static ViewerDocument document(Request request, List<Scenario> scenarios) {
        final ViewerExporter exporter = new ViewerExporter(scenarios);
        if (!request.preset.isEmpty()) {
            if (!request.preset.equals("showcase")) {
                throw new IllegalArgumentException("unknown preset '" + request.preset + "' (known: showcase)");
            }
            return ShowcasePreset.build(exporter, request.root);
        }
        if (request.logs.isEmpty()) {
            throw new IllegalArgumentException("viewer needs --log <file> (one or more) or --preset showcase");
        }
        for (String log : new java.util.TreeSet<>(request.titles.keySet())) {
            known(request, log, "--title");
        }
        for (String log : new java.util.TreeSet<>(request.stories.keySet())) {
            known(request, log, "--story");
        }
        final ViewerDocument doc = new ViewerDocument();
        final Map<String, String> idOf = new HashMap<>();
        for (String log : request.logs) {
            if (idOf.containsKey(log)) {
                continue;  // the same file twice is one run
            }
            final ViewerRun run = exporter.exportLog(request.base.resolve(log), log.replace('\\', '/'),
                    new ViewerExporter.Options("", request.titles.getOrDefault(log, ""), request.stories.getOrDefault(log, "")));
            String id = run.id;
            for (int n = 2; doc.hasRun(id); n++) {
                id = run.id + "-" + n;
            }
            run.id = id;
            idOf.put(log, id);
            doc.add(run);
        }
        for (String[] p : request.pairs) {
            known(request, p[0], "--pair");
            known(request, p[1], "--pair");
            String label = "";
            for (ViewerRun r : doc.runs()) {
                if (r.id.equals(idOf.get(p[0]))) {
                    label = ViewerExporter.caseName(r.scenario);
                }
            }
            doc.addGroup(new ViewerDocument.Group(label.isEmpty() ? idOf.get(p[0]) : label, List.of(idOf.get(p[0]), idOf.get(p[1]))));
        }
        doc.groupTheRest();
        if (request.metricsCsv != null || request.replayMatrixCsv != null) {
            doc.setCards(ResultCards.fromFiles(request.metricsCsv, request.replayMatrixCsv));
        }
        return doc;
    }

    private static void known(Request request, String log, String flag) {
        if (!request.logs.contains(log)) {
            throw new IllegalArgumentException(flag + " names '" + log + "', which is not one of the --log files");
        }
    }
}
