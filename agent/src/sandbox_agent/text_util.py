"""C-locale text rules, as C++ text:: and Java TextUtil: only ASCII white space is trimmed and only
ASCII letters change case."""

_SPACE = " \t\n\v\f\r"


def trim(s: str) -> str:
    return s.strip(_SPACE)


def to_lower(s: str) -> str:
    return "".join(chr(ord(c) + 32) if "A" <= c <= "Z" else c for c in s)


def contains_any(haystack: str, needles, case_sensitive: bool = False) -> bool:
    if case_sensitive:
        return any(n in haystack for n in needles)
    h = to_lower(haystack)
    return any(to_lower(n) in h for n in needles)
