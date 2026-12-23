"""A read-only view of one JSON value that knows its path, so errors name the field (port of C++ /
Java JsonField; the messages are identical)."""
from .text_util import trim


class JsonFieldError(Exception):
    def __init__(self, path: str, problem: str):
        super().__init__(f"{path}: {problem}" if path else problem)
        self.path = path
        self.problem = problem


def type_name(v) -> str:
    if v is None:
        return "null"
    if isinstance(v, dict):
        return "object"
    if isinstance(v, list):
        return "array"
    if isinstance(v, str):
        return "string"
    if isinstance(v, bool):
        return "boolean"
    if isinstance(v, int):
        return "integer"
    if isinstance(v, float):
        return "number"
    return "unsupported value"


def _plain(key: str) -> bool:
    return bool(key) and all(c == "_" or ("a" <= c <= "z") or ("A" <= c <= "Z") or ("0" <= c <= "9") for c in key)


class JsonField:
    def __init__(self, value, path: str = ""):
        self.raw = value
        self.path = path

    def fail(self, problem: str):
        raise JsonFieldError(self.path, problem)

    def _fail_type(self, expected: str):
        self.fail(f"expected {expected}, got {type_name(self.raw)}")

    def _child(self, key: str) -> str:
        if _plain(key):
            return f"{self.path}.{key}" if self.path else key
        return f'{self.path}["{key}"]'

    def require_object(self):
        if not isinstance(self.raw, dict):
            self._fail_type("object")

    def has(self, key: str) -> bool:
        self.require_object()
        return key in self.raw

    def at(self, key: str) -> "JsonField":
        if not self.has(key):
            self.fail(f"missing required field '{key}'")
        return JsonField(self.raw[key], self._child(key))

    def find(self, key: str):
        return JsonField(self.raw[key], self._child(key)) if self.has(key) else None

    def members(self):
        self.require_object()
        return [(k, JsonField(self.raw[k], self._child(k))) for k in sorted(self.raw, key=lambda s: s.encode("utf-8"))]

    def allow_only(self, allowed):
        self.require_object()
        for key, field in self.members():
            if key not in allowed:
                field.fail(f"unknown field '{key}' (allowed: {', '.join(allowed)})")

    def as_string(self) -> str:
        if not isinstance(self.raw, str):
            self._fail_type("string")
        return self.raw

    def as_non_empty_string(self) -> str:
        s = self.as_string()
        if not trim(s):
            self.fail("must not be empty")
        return s

    def as_int(self) -> int:
        if isinstance(self.raw, bool) or not isinstance(self.raw, int):
            self._fail_type("integer")
        return self.raw

    def as_bool(self) -> bool:
        if not isinstance(self.raw, bool):
            self._fail_type("boolean")
        return self.raw

    def string_or(self, key: str, fallback: str) -> str:
        f = self.find(key)
        return f.as_string() if f is not None else fallback

    def bool_or(self, key: str, fallback: bool) -> bool:
        f = self.find(key)
        return f.as_bool() if f is not None else fallback
