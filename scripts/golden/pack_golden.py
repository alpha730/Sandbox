"""Packs the committed subset of build/golden into one deterministic zip (owner decision: CI runs
the parity tests too, so the C++ goldens are committed as a zip that the tests unpack).

    python -I scripts/golden/pack_golden.py build/golden testdata/golden/cpp-golden.zip

Every file under build/golden is included (phase 5: reports/, see wanted()) except the CSV/HTML results of the scripted grids and
of the replay runs (the frozen CLI's replay-matrix.csv is kept) and the schema-replay working
folders (the extracted *-tool-schemas.json files are kept). replay/recordings/ holds 11 C++ live
recordings (model replies on the fictional workspace), so the secret scan matters here. Entries are
sorted and stamped 1980-01-01, so the same goldens always give the same bytes. Run the secret scan
(scripts/golden/scan_secrets.ps1) before committing a new zip.
"""
import sys
import zipfile
from pathlib import Path

FIXED_TIME = (1980, 1, 1, 0, 0, 0)


def wanted(rel: str) -> bool:
    parts = rel.split("/")
    if parts[0] in ("cpp-current", "reports-java"):
        return False  # the C++ binary itself, and local Java check outputs
    if parts[0] == "reports":
        # phase 5: the C++ reports over the golden logs, HTML pages, demos (with their logs) and the
        # grid's metrics.csv; not the reports over the C++ live logs (read in place, not committed)
        if parts[1] == "live":
            return False
        if parts[1] == "grid":
            return len(parts) == 5 and parts[3] == "results" and parts[4] == "metrics.csv"
        return True
    if parts[0] == "scripted" and len(parts) > 2 and parts[2] == "results":
        return False
    if parts[0] == "schemas" and len(parts) > 2:
        return False  # schemas/<suite>/{recording,logs,results}/...
    if parts[0] == "replay" and parts[1].startswith("results"):
        return rel == "replay/results/replay-matrix.csv"  # the frozen CLI's matrix; not its run reports
    return True


def main() -> int:
    if len(sys.argv) != 3:
        print(__doc__, file=sys.stderr)
        return 2
    source, target = Path(sys.argv[1]), Path(sys.argv[2])
    files = sorted(p.relative_to(source).as_posix() for p in source.rglob("*") if p.is_file())
    files = [f for f in files if wanted(f)]
    target.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(target, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as z:
        for rel in files:
            info = zipfile.ZipInfo(rel, FIXED_TIME)
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = 0o644 << 16
            z.writestr(info, (source / rel).read_bytes(), compresslevel=9)
    print(f"{len(files)} files -> {target} ({target.stat().st_size / 1e6:.1f} MB)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
