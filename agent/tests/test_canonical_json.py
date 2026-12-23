"""CanonicalJson reproduces nlohmann dump() byte for byte: every line of every C++ log we have (the
golden scripted grid, the frozen-CLI replay logs, the live recordings and the fixtures) parsed and
written again must give the same bytes."""
from pathlib import Path

import pytest

from sandbox_agent import canonical_json
from support import FIXTURES, cpp_log_folders, golden, read_lines


def _logs():
    g = golden()
    files = sorted((g / "scripted").rglob("*.jsonl")) + sorted((g / "replay").rglob("*.jsonl")) + sorted(FIXTURES.glob("*.jsonl"))
    for folder in cpp_log_folders():
        files += sorted(Path(folder).rglob("*.jsonl"))
    return files


def test_every_cpp_log_line_is_written_back_byte_for_byte():
    files = _logs()
    assert len(files) > 2800
    lines = 0
    for f in files:
        for line in read_lines(f):
            assert canonical_json.dumps(canonical_json.loads(line)) == line, f"{f.name}: {line[:200]}"
            lines += 1
    assert lines > 30000


@pytest.mark.parametrize("value,text", [
    (0.0, "0.0"), (-0.0, "-0.0"), (1.0, "1.0"), (0.5, "0.5"), (5.4, "5.4"), (0.0008, "0.0008"), (0.0001, "0.0001"),
    (1e-05, "1e-05"), (123456789012345.0, "123456789012345.0"), (1e15, "1e+15"), (1.5e16, "1.5e+16"), (2.5e-10, "2.5e-10"),
    (0.1 + 0.2, "0.30000000000000004"), (-12.25, "-12.25"),
])
def test_floats_are_written_as_nlohmann_writes_them(value, text):
    assert canonical_json.format_double(value) == text


def test_strings_keys_and_structure():
    assert canonical_json.dumps({"b": 1, "a": [True, None, "x\"y\\\n\t\u0001é/\u2028"], "A": {}}) == \
        '{"A":{},"a":[true,null,"x\\"y\\\\\\n\\t\\u0001é/\u2028"],"b":1}'
    assert canonical_json.dumps([]) == "[]"
    with pytest.raises(ValueError):
        canonical_json.loads("[NaN]")
