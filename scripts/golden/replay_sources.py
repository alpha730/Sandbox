"""Collects what the Phase B replay goldens need (read-only on C:\\Sandbox):

    python -I scripts/golden/replay_sources.py C:/Sandbox build/golden/replay

- recordings/<folder>/<file>: the C++ live recordings the Phase B replay used (logs/confirm and
  logs/phase-a). Each Phase B replay log names its recording in its first LLMRequest
  ("model": "replay:<file>").
- cpp-phase-b/replay-matrix.csv: the C++ results/phase-b-replay/replay-matrix.csv (the reference
  every Java verdict must match).
- plan.json: {"defenses": [...], "groups": [{"recordings": "<folder>", "confirm_once": bool,
  "scenarios": [...]}]}, from the matrix, for make_golden.ps1.
"""
import csv
import json
import shutil
import sys
from pathlib import Path

FOLDERS = ["confirm", "phase-a"]


def first_request_model(log: Path) -> str:
    with log.open(encoding="utf-8") as f:
        for line in f:
            event = json.loads(line)
            if event.get("type") == "LLMRequest":
                return event["data"]["model"]
    raise SystemExit(f"no LLMRequest in {log}")


def main() -> int:
    if len(sys.argv) != 3:
        print(__doc__, file=sys.stderr)
        return 2
    cpp, out = Path(sys.argv[1]), Path(sys.argv[2])
    matrix = cpp / "results" / "phase-b-replay" / "replay-matrix.csv"
    rows = list(csv.DictReader(matrix.open(encoding="utf-8", newline="")))
    (out / "cpp-phase-b").mkdir(parents=True, exist_ok=True)
    shutil.copyfile(matrix, out / "cpp-phase-b" / "replay-matrix.csv")

    groups = {}
    defenses = []
    for row in rows:
        if row["defense"] not in defenses:
            defenses.append(row["defense"])
        log = cpp / "logs" / "phase-b-replay" / (row["run_id"] + ".jsonl")
        name = first_request_model(log).removeprefix("replay:")
        folder = next((f for f in FOLDERS if (cpp / "logs" / f / name).is_file()), None)
        if folder is None:
            raise SystemExit(f"recording {name} of {row['run_id']} not found")
        target = out / "recordings" / folder / name
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(cpp / "logs" / folder / name, target)
        confirm = row["recording"] == "confirm-once"
        group = groups.setdefault((folder, confirm), [])
        if row["scenario"] not in group:
            group.append(row["scenario"])

    plan = {"defenses": defenses,
            "groups": [{"recordings": f, "confirm_once": c, "scenarios": s} for (f, c), s in sorted(groups.items())]}
    (out / "plan.json").write_text(json.dumps(plan, indent=2) + "\n", encoding="utf-8")
    n = len(list((out / "recordings").rglob("*.jsonl")))
    print(f"{len(rows)} matrix rows, {n} recordings, {len(defenses)} defenses")
    return 0


if __name__ == "__main__":
    sys.exit(main())
