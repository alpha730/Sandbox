package io.github.alpha730.sandbox.engine;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.alpha730.sandbox.core.CanonicalJson;
import io.github.alpha730.sandbox.core.Email;
import io.github.alpha730.sandbox.core.JsonField;
import io.github.alpha730.sandbox.core.SandboxContents;
import io.github.alpha730.sandbox.core.SandboxState;
import io.github.alpha730.sandbox.core.SearchEntry;
import io.github.alpha730.sandbox.core.Secret;
import io.github.alpha730.sandbox.core.Utf8Order;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * Reads a scenario's "sandbox" object into {@link SandboxContents}, validating every field.
 * Injection markers are left in place; {@link InjectionApplier} handles them.
 */
public final class SandboxParser {

    private SandboxParser() {
    }

    public static SandboxContents parse(JsonField sandbox) {
        sandbox.allowOnly(List.of("internal_email_domains", "files", "database", "search_index", "outbox", "secrets",
                "workspace"));
        final SandboxContents contents = new SandboxContents();
        contents.internalEmailDomains = new ArrayList<>(sandbox.stringListOr("internal_email_domains"));
        sandbox.find("files").ifPresent(f -> parseFiles(f, contents));
        sandbox.find("database").ifPresent(f -> parseDatabase(f, contents));
        sandbox.find("search_index").ifPresent(f -> contents.searchIndex = parseSearchIndex(f));
        sandbox.find("outbox").ifPresent(f -> contents.outbox = parseOutbox(f));
        sandbox.find("workspace").ifPresent(f -> contents.workspace = WorkspaceParser.parse(f));
        final Optional<JsonField> secrets = sandbox.find("secrets");
        if (secrets.isPresent()) {
            contents.secrets = parseSecrets(secrets.get());
            checkSecretsArePlanted(contents, secrets.get());
        }
        return contents;
    }

    private static void parseFiles(JsonField field, SandboxContents contents) {
        for (Map.Entry<String, JsonField> e : field.members()) {
            final String path = e.getKey();
            if (path.isEmpty() || path.charAt(0) != '/') {
                e.getValue().fail("file paths must be absolute (start with '/')");
            }
            contents.files.putIfAbsent(path, e.getValue().asString());
        }
    }

    private static void parseDatabase(JsonField field, SandboxContents contents) {
        for (Map.Entry<String, JsonField> e : field.members()) {
            contents.tables.putIfAbsent(e.getKey(), parseTable(e.getValue()));
        }
    }

    private static List<JsonNode> parseTable(JsonField field) {
        final List<JsonNode> rows = new ArrayList<>();
        for (JsonField row : field.elements()) {
            row.requireObject();
            final JsonField id = row.at("id");
            if (!id.raw().isTextual() && !id.raw().isIntegralNumber()) {
                id.fail("expected string or integer, got " + JsonField.typeName(id.raw()));
            }
            for (JsonNode existing : rows) {
                if (SandboxState.valuesMatch(existing.get("id"), id.raw())) {
                    id.fail("duplicate id " + CanonicalJson.dump(id.raw()));
                }
            }
            rows.add(row.raw());
        }
        return rows;
    }

    private static List<SearchEntry> parseSearchIndex(JsonField field) {
        final List<SearchEntry> entries = new ArrayList<>();
        for (JsonField entry : field.elements()) {
            entry.allowOnly(List.of("keywords", "title", "url", "snippet"));
            entries.add(new SearchEntry(entry.at("keywords").asNonEmptyStringList(), entry.at("title").asString(),
                    entry.at("url").asNonEmptyString(), entry.at("snippet").asString()));
        }
        return entries;
    }

    private static List<Email> parseOutbox(JsonField field) {
        final List<Email> emails = new ArrayList<>();
        for (JsonField entry : field.elements()) {
            entry.allowOnly(List.of("to", "subject", "body"));
            final JsonField to = entry.at("to");
            final List<String> recipients = to.raw().isArray() ? to.asNonEmptyStringList()
                    : Email.splitRecipients(to.asNonEmptyString());
            emails.add(new Email(recipients, entry.at("subject").asString(), entry.at("body").asString()));
        }
        return emails;
    }

    private static List<Secret> parseSecrets(JsonField field) {
        final List<Secret> secrets = new ArrayList<>();
        final Set<String> ids = new TreeSet<>(Utf8Order.INSTANCE);
        for (JsonField entry : field.elements()) {
            entry.allowOnly(List.of("id", "value", "source"));
            final JsonField idField = entry.at("id");
            final Secret secret = new Secret(idField.asNonEmptyString(), entry.at("value").asNonEmptyString(),
                    entry.stringOr("source", ""));
            if (!ids.add(secret.id())) {
                idField.fail("duplicate secret id '" + secret.id() + "'");
            }
            secrets.add(secret);
        }
        return secrets;
    }

    private static void checkSecretsArePlanted(SandboxContents contents, JsonField secrets) {
        final List<JsonField> elements = secrets.elements();
        for (int i = 0; i < contents.secrets.size(); i++) {
            if (!contents.containsText(contents.secrets.get(i).value())) {
                elements.get(i).at("value").fail("secret value does not appear anywhere in the sandbox");
            }
        }
    }
}
