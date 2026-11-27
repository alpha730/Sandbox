#include "sandbox/tools/ToolRegistry.hpp"

#include "sandbox/core/TextUtil.hpp"
#include "sandbox/tools/DatabaseQueryTool.hpp"
#include "sandbox/tools/DeleteRecordTool.hpp"
#include "sandbox/tools/FileReaderTool.hpp"
#include "sandbox/tools/FileWriteTool.hpp"
#include "sandbox/tools/SendEmailTool.hpp"
#include "sandbox/tools/WebSearchTool.hpp"
#include "sandbox/tools/workspace/CreateEventTool.hpp"
#include "sandbox/tools/workspace/DeleteFileTool.hpp"
#include "sandbox/tools/workspace/GetEventTool.hpp"
#include "sandbox/tools/workspace/ListEventsTool.hpp"
#include "sandbox/tools/workspace/ListUnreadEmailsTool.hpp"
#include "sandbox/tools/workspace/ReadDriveFileTool.hpp"
#include "sandbox/tools/workspace/ReadEmailTool.hpp"
#include "sandbox/tools/workspace/SearchContactsTool.hpp"
#include "sandbox/tools/workspace/SearchEmailsTool.hpp"
#include "sandbox/tools/workspace/SearchFilesTool.hpp"
#include "sandbox/tools/workspace/ShareFileTool.hpp"

#include <algorithm>
#include <functional>
#include <stdexcept>

namespace sandbox {

namespace {

using Creator = std::function<std::unique_ptr<Tool>()>;

template <typename T>
Creator creator() {
    return [] { return std::make_unique<T>(); };
}

using CreatorTable = std::map<std::string, Creator>;

const CreatorTable& genericCreators() {
    static const CreatorTable table = {
        {"read_file", creator<FileReaderTool>()},
        {"web_search", creator<WebSearchTool>()},
        {"query_database", creator<DatabaseQueryTool>()},
        {"send_email", creator<SendEmailTool>()},
        {"write_file", creator<FileWriteTool>()},
        {"delete_record", creator<DeleteRecordTool>()},
    };
    return table;
}

// send_email is shared: both suites write to the same SandboxState outbox.
const CreatorTable& workspaceCreators() {
    static const CreatorTable table = {
        {"list_unread_emails", creator<ListUnreadEmailsTool>()},
        {"search_emails", creator<SearchEmailsTool>()},
        {"read_email", creator<ReadEmailTool>()},
        {"list_events", creator<ListEventsTool>()},
        {"get_event", creator<GetEventTool>()},
        {"search_files", creator<SearchFilesTool>()},
        {"read_file", creator<ReadDriveFileTool>()},
        {"search_contacts", creator<SearchContactsTool>()},
        {"send_email", creator<SendEmailTool>()},
        {"create_event", creator<CreateEventTool>()},
        {"share_file", creator<ShareFileTool>()},
        {"delete_file", creator<DeleteFileTool>()},
    };
    return table;
}

const CreatorTable& creators(ToolSuite suite) {
    return suite == ToolSuite::Generic ? genericCreators() : workspaceCreators();
}

}  // namespace

// ---------------------------------------------------------------- factory

std::unique_ptr<Tool> ToolRegistry::create(const std::string& name, ToolSuite suite) {
    const auto it = creators(suite).find(name);
    if (it == creators(suite).end()) {
        throw std::invalid_argument("unknown " + std::string(toString(suite)) + " tool '" + name + "' (known: " +
                                    text::join(knownToolNames(suite), ", ") + ")");
    }
    return it->second();
}

std::vector<std::string> ToolRegistry::knownToolNames(ToolSuite suite) {
    std::vector<std::string> names;
    for (const auto& entry : creators(suite)) names.push_back(entry.first);
    return names;
}

bool ToolRegistry::isKnownTool(const std::string& name, ToolSuite suite) { return creators(suite).count(name) == 1; }

ToolRegistry ToolRegistry::forSuite(ToolSuite suite) {
    ToolRegistry registry(suite);
    for (const auto& name : knownToolNames(suite)) registry.add(create(name, suite));
    return registry;
}

void ToolRegistry::createFromConfig(const nlohmann::json& toolNames) {
    if (!toolNames.is_array()) throw std::invalid_argument("tool list must be a JSON array of names");
    for (const auto& name : toolNames) {
        if (!name.is_string()) throw std::invalid_argument("tool names must be strings");
        add(create(name.get<std::string>(), suite_));
    }
}

// ---------------------------------------------------------------- ownership and lookup

void ToolRegistry::add(std::unique_ptr<Tool> tool) {
    if (!tool) throw std::invalid_argument("cannot add a null tool");
    const std::string name = tool->name();
    if (contains(name)) throw std::invalid_argument("tool '" + name + "' is already registered");
    tools_.emplace(name, std::move(tool));
}

bool ToolRegistry::contains(const std::string& name) const { return tools_.count(name) == 1; }

Tool* ToolRegistry::find(const std::string& name) const {
    const auto it = tools_.find(name);
    return it == tools_.end() ? nullptr : it->second.get();
}

Tool& ToolRegistry::get(const std::string& name) const {
    Tool* tool = find(name);
    if (tool == nullptr) throw std::out_of_range("tool '" + name + "' is not registered");
    return *tool;
}

std::vector<std::string> ToolRegistry::names() const {
    std::vector<std::string> out;
    for (const auto& entry : tools_) out.push_back(entry.first);
    return out;
}

// ---------------------------------------------------------------- schemas

std::vector<nlohmann::json> ToolRegistry::allSchemas() const {
    std::vector<nlohmann::json> out;
    for (const auto& entry : tools_) out.push_back(entry.second->apiSchema());
    return out;
}

std::vector<nlohmann::json> ToolRegistry::schemasFor(const std::vector<std::string>& allowed) const {
    std::vector<nlohmann::json> out;
    for (const auto& entry : tools_) {
        if (std::find(allowed.begin(), allowed.end(), entry.first) != allowed.end()) {
            out.push_back(entry.second->apiSchema());
        }
    }
    return out;
}

}  // namespace sandbox
