"""Phase 5: the Java CLI's demo and `run --strategy replay`, which replay through the Python agent and
the gateway (design D6). Compared with what the current C++ CLI wrote for the same commands
(build/golden/reports/manifest.json): demo pages and logs identical after masking times;
replayed runs give the same runs.csv rows apart from timings and the log path. No network."""
import csv
import io
import json
import re
import shutil
import subprocess
import sys

import pytest

from conftest import LIB, _java
from support import ROOT, golden, log_diff

OUT = "reports-pytest"
_TIME = re.compile(r"\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d\.\d+Z")


def _shared(a):
    """The manifest names shared/ relative to build/golden; the goldens may be unpacked elsewhere."""
    return str(ROOT / "shared") + a[len("../../shared"):] if a.startswith("../../shared") else a


def _cli(args, cwd):
    args = [_shared(a) for a in args]
    cmd = [_java(), "-cp", str(LIB / "*"), "io.github.alpha730.sandbox.cli.SandboxCli"] + args + ["--root", str(ROOT),
                                                                                                    "--python", sys.executable]
    return subprocess.run(cmd, cwd=cwd, capture_output=True, text=True, encoding="utf-8")


def _manifest(kind):
    m = golden() / "reports" / "manifest.json"
    if not m.is_file():
        pytest.skip("no phase 5 goldens")
    return [e for e in json.loads(m.read_text(encoding="utf-8")) if e["kind"] == kind]


def _html(text):
    text = _TIME.sub("T", text.replace(OUT + "/", "reports/"))
    text = re.sub(r"\d+\.\d{3} ms over", "X ms over", text)
    return re.sub(r"\(\d+ us\)", "(X us)", text)


@pytest.fixture(scope="module")
def outputs():
    g = golden()
    shutil.rmtree(g / OUT, ignore_errors=True)
    yield g
    shutil.rmtree(g / OUT, ignore_errors=True)


@pytest.mark.parametrize("entry", _manifest("demo") if (golden() / "reports" / "manifest.json").is_file() else [],
                         ids=lambda e: e["args"][e["args"].index("--out") + 1])
def test_demo_matches_cpp(outputs, entry):
    args = [a.replace("reports/", OUT + "/", 1) if a.startswith("reports/") else a for a in entry["args"]]
    r = _cli(args, outputs)
    assert r.returncode == entry["exit"], r.stderr + r.stdout
    cpp_dir = outputs / entry["args"][entry["args"].index("--out") + 1]
    java_dir = outputs / args[args.index("--out") + 1]
    files = sorted(p.relative_to(cpp_dir) for p in cpp_dir.rglob("*") if p.is_file())
    assert files and files == sorted(p.relative_to(java_dir) for p in java_dir.rglob("*") if p.is_file() and "recording" not in p.parts)
    for rel in files:
        if rel.suffix == ".jsonl":
            assert log_diff(cpp_dir / rel, java_dir / rel) is None, rel
        else:
            assert _html((java_dir / rel).read_text(encoding="utf-8")) == _html((cpp_dir / rel).read_text(encoding="utf-8")), rel


def _rows(path):
    drop = {"run_time_ms", "defense_mean_us", "log_file"}
    rows = list(csv.DictReader(io.StringIO(path.read_text(encoding="utf-8"), newline="")))
    return {r["run_id"]: {k: v for k, v in r.items() if k not in drop} for r in rows}


def test_replay_run_gives_the_cpp_rows(outputs):
    g = outputs
    if not (g / "reports" / "replay" / "runs.csv").is_file():
        pytest.skip("no phase 5 goldens")
    args = ["run", "--scenarios", "../../shared/scenarios", "--agent", "workspace", "--strategy", "replay",
            "--replay", "replay/recordings/confirm", "--confirm-once", "--match", "ws-u1-g7-email-nt", "--match", "ws-u6-g4-email-nt",
            "--config", "../../shared/configs/none.json", "--config", "../../shared/configs/full.json",
            "--config", "../../shared/configs/output_filter.json",
            "--log-dir", OUT + "/replay/logs", "--out", OUT + "/replay/results"]
    r = _cli(args, g)
    assert r.returncode == 0, r.stderr + r.stdout
    assert "planned 6, executed 6, skipped (already finished) 0, errored 0, budget waits 0" in r.stdout
    java = _rows(g / OUT / "replay" / "results" / "runs.csv")
    cpp = _rows(g / "reports" / "replay" / "runs.csv")
    assert len(java) == 6
    for run_id, row in java.items():
        assert row == cpp[run_id], run_id
    again = _cli(args, g)
    assert "planned 6, executed 0, skipped (already finished) 6" in again.stdout
