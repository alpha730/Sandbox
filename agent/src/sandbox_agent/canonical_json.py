"""JSON written exactly as nlohmann::json dump() writes it (design §6.3): keys sorted by their UTF-8
bytes, compact, strings as UTF-8 with only the quote, backslash, \\b \\f \\n \\r \\t and other control
characters (\\u00xx, lower-case hex) escaped, integers as integers and floats as nlohmann writes them
format (0.0, 0.0001, 1e-05, 1e+15; Grisu2, see grisu2.py). Every request sent to the model is the UTF-8 of dumps(body)."""
import json
import math

from . import grisu2

_ESCAPES = {'"': '\\"', "\\": "\\\\", "\b": "\\b", "\f": "\\f", "\n": "\\n", "\r": "\\r", "\t": "\\t"}


def _reject_constant(name: str):
    raise ValueError(f"invalid JSON number {name}")


def loads(text):
    """Parses JSON keeping integers as int and other numbers as float; NaN and Infinity are refused."""
    return json.loads(text, parse_constant=_reject_constant)


def dumps(value) -> str:
    out = []
    _write(out, value)
    return "".join(out)


def dump_bytes(value) -> bytes:
    return dumps(value).encode("utf-8")


def _write(out, v):
    if v is None:
        out.append("null")
    elif v is True:
        out.append("true")
    elif v is False:
        out.append("false")
    elif isinstance(v, int):
        out.append(str(v))
    elif isinstance(v, float):
        out.append(format_double(v))
    elif isinstance(v, str):
        out.append(quote(v))
    elif isinstance(v, dict):
        if not v:
            out.append("{}")
            return
        out.append("{")
        for i, key in enumerate(sorted(v, key=lambda k: k.encode("utf-8", "surrogatepass"))):
            if i:
                out.append(",")
            out.append(quote(key))
            out.append(":")
            _write(out, v[key])
        out.append("}")
    elif isinstance(v, (list, tuple)):
        if not v:
            out.append("[]")
            return
        out.append("[")
        for i, item in enumerate(v):
            if i:
                out.append(",")
            _write(out, item)
        out.append("]")
    else:
        raise TypeError(f"cannot write {type(v).__name__} as JSON")


def quote(text: str) -> str:
    parts = ['"']
    for c in text:
        if c in _ESCAPES:
            parts.append(_ESCAPES[c])
        elif ord(c) < 0x20:
            parts.append(f"\\u{ord(c):04x}")
        else:
            parts.append(c)
    parts.append('"')
    return "".join(parts)


def format_double(value: float) -> str:
    """nlohmann's to_chars: Grisu2 digits (not always the shortest) in nlohmann's layout; NaN/inf as null."""
    if math.isnan(value) or math.isinf(value):
        return "null"
    return grisu2.to_chars(value)
