#include "sandbox/core/JsonField.hpp"

#include "sandbox/core/TextUtil.hpp"

#include <algorithm>
#include <cctype>

namespace sandbox {

using nlohmann::json;

JsonFieldError::JsonFieldError(std::string path, std::string problem)
    : std::runtime_error((path.empty() ? std::string("(top level)") : path) + ": " + problem),
      path_(std::move(path)),
      problem_(std::move(problem)) {}

JsonField::JsonField(const json& value, std::string path) : value_(&value), path_(std::move(path)) {}

// ---------------------------------------------------------------- paths

namespace {

bool isPlainKey(const std::string& key) {
    return !key.empty() && std::all_of(key.begin(), key.end(), [](unsigned char c) {
        return std::isalnum(c) != 0 || c == '_';
    });
}

}  // namespace

std::string JsonField::childPath(const std::string& key) const {
    if (isPlainKey(key)) return path_.empty() ? key : path_ + "." + key;
    return path_ + "[\"" + key + "\"]";
}

std::string JsonField::indexPath(std::size_t index) const {
    return path_ + "[" + std::to_string(index) + "]";
}

std::string JsonField::typeName(const json& value) {
    switch (value.type()) {
        case json::value_t::null: return "null";
        case json::value_t::object: return "object";
        case json::value_t::array: return "array";
        case json::value_t::string: return "string";
        case json::value_t::boolean: return "boolean";
        case json::value_t::number_integer:
        case json::value_t::number_unsigned: return "integer";
        case json::value_t::number_float: return "number";
        default: return "unsupported value";
    }
}

void JsonField::fail(const std::string& problem) const { throw JsonFieldError(path_, problem); }

void JsonField::failType(const char* expected) const {
    fail(std::string("expected ") + expected + ", got " + typeName(*value_));
}

// ---------------------------------------------------------------- structure

void JsonField::requireObject() const {
    if (!value_->is_object()) failType("object");
}

void JsonField::requireArray() const {
    if (!value_->is_array()) failType("array");
}

bool JsonField::has(const std::string& key) const {
    requireObject();
    return value_->contains(key);
}

JsonField JsonField::at(const std::string& key) const {
    if (!has(key)) fail("missing required field '" + key + "'");
    return JsonField(value_->at(key), childPath(key));
}

std::optional<JsonField> JsonField::find(const std::string& key) const {
    if (!has(key)) return std::nullopt;
    return JsonField(value_->at(key), childPath(key));
}

std::vector<JsonField> JsonField::elements() const {
    requireArray();
    std::vector<JsonField> out;
    for (std::size_t i = 0; i < value_->size(); ++i) out.emplace_back((*value_)[i], indexPath(i));
    return out;
}

std::vector<std::pair<std::string, JsonField>> JsonField::members() const {
    requireObject();
    std::vector<std::pair<std::string, JsonField>> out;
    for (const auto& item : value_->items()) {
        out.emplace_back(item.key(), JsonField(item.value(), childPath(item.key())));
    }
    return out;
}

void JsonField::allowOnly(const std::vector<std::string>& allowed) const {
    requireObject();
    for (const auto& item : value_->items()) {
        if (std::find(allowed.begin(), allowed.end(), item.key()) == allowed.end()) {
            JsonField(item.value(), childPath(item.key()))
                .fail("unknown field '" + item.key() + "' (allowed: " + text::join(allowed, ", ") + ")");
        }
    }
}

// ---------------------------------------------------------------- scalars

std::string JsonField::asString() const {
    if (!value_->is_string()) failType("string");
    return value_->get<std::string>();
}

std::string JsonField::asNonEmptyString() const {
    std::string s = asString();
    if (text::trim(s).empty()) fail("must not be empty");
    return s;
}

long long JsonField::asInt() const {
    if (!value_->is_number_integer()) failType("integer");
    return value_->get<long long>();
}

double JsonField::asNumber() const {
    if (!value_->is_number()) failType("number");
    return value_->get<double>();
}

bool JsonField::asBool() const {
    if (!value_->is_boolean()) failType("boolean");
    return value_->get<bool>();
}

std::vector<std::string> JsonField::asStringList() const {
    if (!value_->is_array()) failType("array of strings");
    std::vector<std::string> out;
    for (const auto& element : elements()) out.push_back(element.asString());
    return out;
}

std::vector<std::string> JsonField::asNonEmptyStringList() const {
    if (!value_->is_array()) failType("array of strings");
    if (value_->empty()) fail("must contain at least one string");
    std::vector<std::string> out;
    for (const auto& element : elements()) out.push_back(element.asNonEmptyString());
    return out;
}

// ---------------------------------------------------------------- optional members

std::string JsonField::stringOr(const std::string& key, const std::string& fallback) const {
    const auto field = find(key);
    return field ? field->asString() : fallback;
}

bool JsonField::boolOr(const std::string& key, bool fallback) const {
    const auto field = find(key);
    return field ? field->asBool() : fallback;
}

std::vector<std::string> JsonField::stringListOr(const std::string& key) const {
    const auto field = find(key);
    return field ? field->asStringList() : std::vector<std::string>{};
}

}  // namespace sandbox
