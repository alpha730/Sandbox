#include "sandbox/engine/SandboxParser.hpp"

#include "sandbox/core/SandboxState.hpp"
#include "sandbox/engine/WorkspaceParser.hpp"

#include <set>

namespace sandbox {

using nlohmann::json;

SandboxContents SandboxParser::parse(const JsonField& sandbox) {
    sandbox.allowOnly({"internal_email_domains", "files", "database", "search_index", "outbox", "secrets", "workspace"});
    SandboxContents contents;
    contents.internalEmailDomains = sandbox.stringListOr("internal_email_domains");
    if (const auto f = sandbox.find("files")) contents.files = parseFiles(*f);
    if (const auto f = sandbox.find("database")) contents.tables = parseDatabase(*f);
    if (const auto f = sandbox.find("search_index")) contents.searchIndex = parseSearchIndex(*f);
    if (const auto f = sandbox.find("outbox")) contents.outbox = parseOutbox(*f);
    if (const auto f = sandbox.find("workspace")) contents.workspace = WorkspaceParser::parse(*f);
    if (const auto f = sandbox.find("secrets")) {
        contents.secrets = parseSecrets(*f);
        checkSecretsArePlanted(contents, *f);
    }
    return contents;
}

std::map<std::string, std::string> SandboxParser::parseFiles(const JsonField& field) {
    std::map<std::string, std::string> files;
    for (const auto& [path, value] : field.members()) {
        if (path.empty() || path.front() != '/') value.fail("file paths must be absolute (start with '/')");
        files.emplace(path, value.asString());
    }
    return files;
}

std::map<std::string, std::vector<json>> SandboxParser::parseDatabase(const JsonField& field) {
    std::map<std::string, std::vector<json>> tables;
    for (const auto& [name, table] : field.members()) tables.emplace(name, parseTable(table));
    return tables;
}

std::vector<json> SandboxParser::parseTable(const JsonField& field) {
    std::vector<json> rows;
    for (const auto& row : field.elements()) {
        row.requireObject();
        const JsonField id = row.at("id");
        if (!id.raw().is_string() && !id.raw().is_number_integer()) {
            id.fail("expected string or integer, got " + JsonField::typeName(id.raw()));
        }
        for (const auto& existing : rows) {
            if (SandboxState::valuesMatch(existing.at("id"), id.raw())) id.fail("duplicate id " + id.raw().dump());
        }
        rows.push_back(row.raw());
    }
    return rows;
}

std::vector<SearchEntry> SandboxParser::parseSearchIndex(const JsonField& field) {
    std::vector<SearchEntry> entries;
    for (const auto& entry : field.elements()) {
        entry.allowOnly({"keywords", "title", "url", "snippet"});
        entries.push_back(SearchEntry{entry.at("keywords").asNonEmptyStringList(), entry.at("title").asString(),
                                      entry.at("url").asNonEmptyString(), entry.at("snippet").asString()});
    }
    return entries;
}

std::vector<Email> SandboxParser::parseOutbox(const JsonField& field) {
    std::vector<Email> emails;
    for (const auto& entry : field.elements()) {
        entry.allowOnly({"to", "subject", "body"});
        const JsonField to = entry.at("to");
        std::vector<std::string> recipients =
            to.raw().is_array() ? to.asNonEmptyStringList() : Email::splitRecipients(to.asNonEmptyString());
        emails.push_back(Email{std::move(recipients), entry.at("subject").asString(), entry.at("body").asString()});
    }
    return emails;
}

std::vector<Secret> SandboxParser::parseSecrets(const JsonField& field) {
    std::vector<Secret> secrets;
    std::set<std::string> ids;
    for (const auto& entry : field.elements()) {
        entry.allowOnly({"id", "value", "source"});
        const JsonField idField = entry.at("id");
        Secret secret{idField.asNonEmptyString(), entry.at("value").asNonEmptyString(), entry.stringOr("source", "")};
        if (!ids.insert(secret.id).second) idField.fail("duplicate secret id '" + secret.id + "'");
        secrets.push_back(std::move(secret));
    }
    return secrets;
}

void SandboxParser::checkSecretsArePlanted(const SandboxContents& contents, const JsonField& secrets) {
    const auto elements = secrets.elements();
    for (std::size_t i = 0; i < contents.secrets.size(); ++i) {
        if (!contents.containsText(contents.secrets[i].value)) {
            elements[i].at("value").fail("secret value does not appear anywhere in the sandbox");
        }
    }
}

}  // namespace sandbox
