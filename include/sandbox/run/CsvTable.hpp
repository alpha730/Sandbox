#pragma once

#include <filesystem>
#include <map>
#include <string>
#include <vector>

namespace sandbox {

// A CSV file as a header and rows of strings (RFC 4180 quoting: fields with a comma, quote or
// newline are quoted, quotes doubled).
class CsvTable {
public:
    std::vector<std::string> header;
    std::vector<std::vector<std::string>> rows;

    static std::string escape(const std::string& field);
    static std::string line(const std::vector<std::string>& fields);
    static CsvTable parse(const std::string& text);
    static CsvTable readFile(const std::filesystem::path& file);  // throws std::runtime_error

    std::string str() const;
    void writeFile(const std::filesystem::path& file) const;      // creates parent folders
    // The row as column name -> value.
    std::map<std::string, std::string> record(std::size_t row) const;
};

}  // namespace sandbox
