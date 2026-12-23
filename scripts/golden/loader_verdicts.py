"""Records the C++ loader's verdict on every case of the loader corpus (phase 1).

Runs `<sandbox_cli> list-scenarios --scenarios build/golden/loader/cases/<case>` from the project
root for each case in cases.json and writes verdicts.json: {case: {exit, stdout, stderr}}.
The C++ CLI is run read-only: it only reads the case folder and prints.

Usage (from the project root):
  python -I scripts/golden/loader_verdicts.py <sandbox_cli.exe> build/golden/loader
Standard library only.
"""

import json
import subprocess
import sys
from pathlib import Path


def main():
    cli, out = sys.argv[1], Path(sys.argv[2])
    cases = json.loads((out / "cases.json").read_text(encoding="utf-8"))
    verdicts = {}
    for name in cases:
        folder = (out / "cases" / name).as_posix()
        done = subprocess.run([cli, "list-scenarios", "--scenarios", folder], capture_output=True, timeout=120)
        verdicts[name] = {
            "exit": done.returncode,
            "stdout": done.stdout.decode("utf-8").replace("\r\n", "\n"),
            "stderr": done.stderr.decode("utf-8").replace("\r\n", "\n"),
        }
    (out / "verdicts.json").write_text(json.dumps(verdicts, indent=2, ensure_ascii=False) + "\n",
                                       encoding="utf-8", newline="\n")
    rejected = sum(1 for v in verdicts.values() if v["exit"] != 0)
    print(f"{len(verdicts)} cases: {len(verdicts) - rejected} accepted, {rejected} rejected -> {(out / 'verdicts.json').as_posix()}")


if __name__ == "__main__":
    main()
