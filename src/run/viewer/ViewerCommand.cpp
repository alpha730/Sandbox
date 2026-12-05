#include "sandbox/run/viewer/ViewerCommand.hpp"

#include "sandbox/run/viewer/ResultCards.hpp"
#include "sandbox/run/viewer/ShowcasePreset.hpp"
#include "sandbox/run/viewer/ViewerExporter.hpp"
#include "sandbox/run/viewer/ViewerPage.hpp"

#include <fstream>
#include <sstream>
#include <stdexcept>

namespace sandbox {

namespace fs = std::filesystem;

std::pair<std::string, std::string> ViewerCommand::split(const std::string& text, char separator, const char* what) {
    const std::size_t at = text.find(separator);
    if (at == std::string::npos || at == 0 || at + 1 == text.size()) {
        throw std::invalid_argument(std::string(what) + " must look like " + (separator == '=' ? "<log>=<text>" : "<logA>,<logB>") +
                                    ", got '" + text + "'");
    }
    return {text.substr(0, at), text.substr(at + 1)};
}

void ViewerCommand::Request::addTitle(const std::string& assignment) { titles.insert(split(assignment, '=', "--title")); }
void ViewerCommand::Request::addStory(const std::string& assignment) { stories.insert(split(assignment, '=', "--story")); }
void ViewerCommand::Request::addPair(const std::string& pair) { pairs.push_back(split(pair, ',', "--pair")); }

ViewerDocument ViewerCommand::document(const Request& request, const std::vector<Scenario>& scenarios) {
    const ViewerExporter exporter(scenarios);
    if (!request.preset.empty()) {
        if (request.preset != "showcase") throw std::invalid_argument("unknown preset '" + request.preset + "' (known: showcase)");
        return ShowcasePreset::build(exporter, request.root);
    }
    if (request.logs.empty()) throw std::invalid_argument("viewer needs --log <file> (one or more) or --preset showcase");
    const auto known = [&](const std::string& log, const char* flag) {
        for (const auto& l : request.logs) {
            if (l == log) return;
        }
        throw std::invalid_argument(std::string(flag) + " names '" + log + "', which is not one of the --log files");
    };
    for (const auto& [log, value] : request.titles) known(log, "--title");
    for (const auto& [log, value] : request.stories) known(log, "--story");

    ViewerDocument doc;
    std::map<std::string, std::string> idOf;  // log -> run id (unique)
    for (const auto& log : request.logs) {
        if (idOf.count(log)) continue;  // the same file twice is one run
        ViewerExporter::Options o;
        o.title = request.titles.count(log) ? request.titles.at(log) : "";
        o.story = request.stories.count(log) ? request.stories.at(log) : "";
        ViewerRun run = exporter.exportLog(log, o);
        std::string id = run.id;
        for (int n = 2; doc.hasRun(id); ++n) id = run.id + "-" + std::to_string(n);
        run.id = id;
        idOf[log] = id;
        doc.add(std::move(run));
    }
    for (const auto& [a, b] : request.pairs) {
        known(a, "--pair");
        known(b, "--pair");
        std::string label;
        for (const auto& r : doc.runs()) {
            if (r.id == idOf[a]) label = r.scenario.rfind("ws-", 0) == 0 ? r.scenario.substr(3) : r.scenario;
        }
        doc.addGroup({label.empty() ? idOf[a] : label, {idOf[a], idOf[b]}});
    }
    doc.groupTheRest();
    if (!request.metricsCsv.empty() || !request.replayMatrixCsv.empty()) {
        doc.setCards(ResultCards::fromFiles(request.metricsCsv, request.replayMatrixCsv));
    }
    return doc;
}

ViewerCommand::Summary ViewerCommand::execute(const Request& request, const std::vector<Scenario>& scenarios) {
    const ViewerDocument doc = document(request, scenarios);
    std::string htmlTemplate = ViewerPage::builtInTemplate();
    if (!request.templateFile.empty()) {
        std::ifstream in(request.templateFile, std::ios::binary);
        if (!in) throw std::runtime_error("cannot read template " + request.templateFile.generic_string());
        std::ostringstream text;
        text << in.rdbuf();
        htmlTemplate = text.str();
    }
    const nlohmann::json data = doc.toJson();
    const std::string html = ViewerPage::render(htmlTemplate, data);
    ViewerPage::write(request.out, html);
    return {doc.runs().size(), doc.groups().size(), data["cards"].size(), html.size()};
}

}  // namespace sandbox
