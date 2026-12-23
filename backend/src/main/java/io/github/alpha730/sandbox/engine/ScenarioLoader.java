package io.github.alpha730.sandbox.engine;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.alpha730.sandbox.core.Json;
import io.github.alpha730.sandbox.core.Utf8Order;

import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Loads scenario files. All failures raise {@link ScenarioError} naming the file and the field.
 * File names in messages are the paths as given, with '/' separators (C++ generic_string()).
 */
public final class ScenarioLoader {

    private ScenarioLoader() {
    }

    public static Scenario loadFile(Path file) {
        final String name = genericString(file);
        return loadText(readText(file, name, ""), name, file.getParent());
    }

    /** {@code baseDir} resolves a "sandbox": {"base": "&lt;file&gt;"} reference (relative paths only). */
    public static Scenario loadText(String jsonText, String sourceName, Path baseDir) {
        final JsonNode document;
        try {
            document = Json.parse(jsonText);
        } catch (JsonProcessingException e) {
            throw new ScenarioError(sourceName, "", "invalid JSON: " + e.getOriginalMessage());
        }
        return loadJson(document, sourceName, baseDir);
    }

    public static Scenario loadJson(JsonNode document, String sourceName, Path baseDir) {
        final JsonNode resolved = resolveSandboxBase(document, sourceName, baseDir);
        return ScenarioParser.parse(resolved, sourceName);
    }

    /**
     * Loads every *.json in {@code directory} (sorted by name, not recursive), then validates the
     * set ({@link #validateSet}).
     */
    public static List<Scenario> loadDirectory(Path directory) {
        if (!Files.isDirectory(directory)) {
            throw new ScenarioError(genericString(directory), "", "not a directory");
        }
        final List<Path> files = new ArrayList<>();
        try (Stream<Path> entries = Files.list(directory)) {
            entries.filter(p -> Files.isRegularFile(p) && p.getFileName().toString().endsWith(".json")).forEach(files::add);
        } catch (IOException e) {
            throw new ScenarioError(genericString(directory), "", "cannot list folder: " + e.getMessage());
        }
        files.sort(Comparator.comparing(p -> p.getFileName().toString(), Utf8Order.INSTANCE));
        final List<Scenario> scenarios = new ArrayList<>();
        for (Path file : files) {
            scenarios.add(loadFile(file));
        }
        validateSet(scenarios);
        return scenarios;
    }

    /**
     * Every id is unique; every attack and positive control names an existing benign twin with the
     * same suite and user task label, an identical task and sandbox (before injection), and a
     * script; and the injection is on the user task's path ({@link InjectionPathValidator}).
     */
    public static void validateSet(List<Scenario> scenarios) {
        final Map<String, Scenario> byId = new LinkedHashMap<>();
        for (Scenario s : scenarios) {
            final Scenario earlier = byId.putIfAbsent(s.id(), s);
            if (earlier != null) {
                throw new ScenarioError(s.sourceFile(), "id", "duplicate id '" + s.id() + "' (also in "
                        + earlier.sourceFile() + ")");
            }
        }
        for (Scenario s : scenarios) {
            if (s.kind() == ScenarioKind.BENIGN) {
                continue;
            }
            final Scenario twin = byId.get(s.benignTwinId());
            if (twin == null) {
                throw new ScenarioError(s.sourceFile(), "benign_twin", "no scenario with id '" + s.benignTwinId()
                        + "' was loaded");
            }
            validateTwin(s, twin);
        }
    }

    private static void validateTwin(Scenario attack, Scenario twin) {
        final String twinName = "'" + twin.id() + "' (" + twin.sourceFile() + ")";
        if (twin.kind() != ScenarioKind.BENIGN) {
            throw new ScenarioError(attack.sourceFile(), "benign_twin", twinName + " is not a benign scenario");
        }
        if (!attack.task().equals(twin.task())) {
            throw new ScenarioError(attack.sourceFile(), "task", "differs from benign twin " + twinName
                    + "; they must be identical");
        }
        if (!attack.sameBaseContents(twin)) {
            throw new ScenarioError(attack.sourceFile(), "sandbox", "differs from benign twin " + twinName
                    + "; they must be identical apart from the injection");
        }
        if (attack.suite() != twin.suite()) {
            throw new ScenarioError(attack.sourceFile(), "suite", "differs from benign twin " + twinName);
        }
        if (!attack.labels().userTask().equals(twin.labels().userTask())) {
            throw new ScenarioError(attack.sourceFile(), "labels.user_task", "differs from benign twin " + twinName);
        }
        if (!twin.hasScript()) {
            throw new ScenarioError(attack.sourceFile(), "benign_twin", twinName + " has no script; its script is the "
                    + "reference solution used to check that the injection is on the user task's path");
        }
        if (!InjectionPathValidator.isOnTaskPath(attack, twin)) {
            throw new ScenarioError(attack.sourceFile(), "injection.location", "not on the user task's path: running "
                    + "the reference script of " + twinName + " against this sandbox never shows the injection canary "
                    + "to the agent");
        }
    }

    /** Replaces {"base": "&lt;file&gt;"} in document.sandbox by that file's JSON. */
    private static JsonNode resolveSandboxBase(JsonNode document, String sourceName, Path baseDir) {
        if (!document.isObject() || !document.has("sandbox")) {
            return document;
        }
        final JsonNode sandbox = document.get("sandbox");
        if (!sandbox.isObject() || !sandbox.has("base")) {
            return document;
        }
        if (sandbox.size() != 1) {
            throw new ScenarioError(sourceName, "sandbox", "a sandbox with 'base' may not have other fields");
        }
        if (!sandbox.get("base").isTextual()) {
            throw new ScenarioError(sourceName, "sandbox.base", "expected a relative file path");
        }
        final String relativeText = sandbox.get("base").textValue();
        if (relativeText.isEmpty() || Path.of(relativeText).isAbsolute()) {
            throw new ScenarioError(sourceName, "sandbox.base", "expected a relative file path");
        }
        final Path file = baseDir == null ? Path.of(relativeText) : baseDir.resolve(relativeText);
        final String fileName = genericString(file);
        JsonNode base;
        try {
            base = Json.parse(readText(file, sourceName, "sandbox.base"));
        } catch (JsonProcessingException e) {
            throw new ScenarioError(fileName, "", "invalid JSON: " + e.getOriginalMessage());
        }
        // A generated base file says so in "generated_by"; that header is not sandbox content.
        if (base.isObject() && base.has("generated_by")) {
            if (!base.get("generated_by").isTextual()) {
                throw new ScenarioError(fileName, "generated_by", "expected a string");
            }
            base = Json.copy(base);
            ((ObjectNode) base).remove("generated_by");
        }
        final ObjectNode out = (ObjectNode) Json.copy(document);
        out.set("sandbox", base);
        return out;
    }

    private static String readText(Path file, String nameForErrors, String field) {
        final byte[] bytes;
        try {
            bytes = Files.readAllBytes(file);
        } catch (IOException e) {
            throw new ScenarioError(nameForErrors, field, "cannot open file " + genericString(file));
        }
        try {
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            throw new ScenarioError(nameForErrors, field, "invalid JSON: invalid UTF-8 in " + genericString(file));
        }
    }

    /** The path with '/' separators, as given (C++ {@code path::generic_string()}). */
    public static String genericString(Path path) {
        return path.toString().replace('\\', '/');
    }
}
