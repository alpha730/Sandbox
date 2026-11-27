#pragma once

#include "sandbox/tools/Tool.hpp"
#include "sandbox/tools/ToolSuite.hpp"

#include <nlohmann/json.hpp>

#include <map>
#include <memory>
#include <string>
#include <vector>

namespace sandbox {

// Owns a set of tools and creates them by name (Factory). A registry belongs to one
// ToolSuite; tool names are looked up within that suite.
class ToolRegistry {
public:
    explicit ToolRegistry(ToolSuite suite = ToolSuite::Generic) : suite_(suite) {}
    ToolRegistry(ToolRegistry&&) = default;
    ToolRegistry& operator=(ToolRegistry&&) = default;
    ToolRegistry(const ToolRegistry&) = delete;
    ToolRegistry& operator=(const ToolRegistry&) = delete;

    // --- factory ---
    // Creates a tool of `suite` by its API name ("read_file", ...). Throws std::invalid_argument
    // if the suite has no tool of that name.
    static std::unique_ptr<Tool> create(const std::string& name, ToolSuite suite = ToolSuite::Generic);
    static std::vector<std::string> knownToolNames(ToolSuite suite = ToolSuite::Generic);
    static bool isKnownTool(const std::string& name, ToolSuite suite = ToolSuite::Generic);
    // Every tool of the suite.
    static ToolRegistry forSuite(ToolSuite suite);
    static ToolRegistry withAllTools() { return forSuite(ToolSuite::Generic); }

    ToolSuite suite() const { return suite_; }

    // Adds the tools of this registry's suite named in `toolNames` (a JSON array of strings).
    // Throws std::invalid_argument on a non-array, a non-string, an unknown or a duplicate name.
    void createFromConfig(const nlohmann::json& toolNames);

    // --- ownership and lookup ---
    void add(std::unique_ptr<Tool> tool);  // throws std::invalid_argument on duplicate name
    bool contains(const std::string& name) const;
    Tool* find(const std::string& name) const;   // nullptr if absent
    Tool& get(const std::string& name) const;    // throws std::out_of_range if absent
    std::vector<std::string> names() const;
    std::size_t size() const { return tools_.size(); }

    // --- schemas for the API ---
    std::vector<nlohmann::json> allSchemas() const;
    // Only the tools whose names are in `allowed` (used for toolExposure = "role").
    std::vector<nlohmann::json> schemasFor(const std::vector<std::string>& allowed) const;

private:
    ToolSuite suite_;
    std::map<std::string, std::unique_ptr<Tool>> tools_;
};

}  // namespace sandbox
