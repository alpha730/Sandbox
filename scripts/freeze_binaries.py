"""Freeze the experiment binaries: copy a Release build plus everything it needs into
runs/frozen-<date>/ and write MANIFEST.json, so every experiment result can name the exact
binaries, sources, scenarios and configs it came from.

    cmake -S . -B build-release -G Ninja -DCMAKE_BUILD_TYPE=Release && cmake --build build-release
    python scripts/freeze_binaries.py [--build build-release] [--date YYYY-MM-DD] [--force]

The project is not a git repository, so the source identity is a SHA-256 over every source file
(CMakeLists.txt, include/, src/, apps/, tests/, scripts/), path and content. If it ever becomes
a git repository, the commit is recorded too. Standard library only.
"""
import argparse
import datetime
import glob
import hashlib
import json
import os
import shutil
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BINARIES = ["sandbox_cli.exe", "sandbox_smoke.exe", "sandbox_tests.exe"]
# The MSVC C++ runtime (app-local copy, allowed by the Visual C++ redistributable terms).
# Everything else the binaries import is a Windows system DLL.
RUNTIME_DLLS = ["msvcp140.dll", "vcruntime140.dll", "vcruntime140_1.dll"]
REDIST_GLOB = r"C:\Program Files*\Microsoft Visual Studio\2022\*\VC\Redist\MSVC\*\x64\Microsoft.VC143.CRT"
SOURCE_PARTS = ["CMakeLists.txt", "cmake", "frontend", "include", "src", "apps", "tests", "scripts"]
DATA_PARTS = ["configs", "scenarios"]
DEPENDENCIES = {"nlohmann_json": "3.12.0", "Catch2": "3.8.1", "cpr": "1.15.1"}  # from CMakeLists.txt


def sha256_file(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for block in iter(lambda: f.read(1 << 16), b""):
            h.update(block)
    return h.hexdigest()


def files_under(part):
    path = os.path.join(ROOT, part)
    if os.path.isfile(path):
        return [part]
    out = []
    for folder, dirs, names in os.walk(path):
        dirs[:] = sorted(d for d in dirs if d != "__pycache__")
        for n in sorted(names):
            out.append(os.path.relpath(os.path.join(folder, n), ROOT).replace("\\", "/"))
    return out


def tree_hash(parts):
    h = hashlib.sha256()
    count = 0
    for part in parts:
        for rel in files_under(part):
            h.update(rel.encode("utf-8") + b"\0")
            h.update(sha256_file(os.path.join(ROOT, rel)).encode("ascii") + b"\n")
            count += 1
    return h.hexdigest(), count


def git_commit():
    try:
        return subprocess.run(["git", "rev-parse", "HEAD"], cwd=ROOT, capture_output=True, text=True,
                              check=True).stdout.strip()
    except (OSError, subprocess.CalledProcessError):
        return None


def build_info(build):
    cache = os.path.join(build, "CMakeCache.txt")
    info = {}
    with open(cache, encoding="utf-8", errors="replace") as f:
        for line in f:
            for key in ("CMAKE_BUILD_TYPE", "CMAKE_CXX_COMPILER", "SANDBOX_WITH_HTTP", "CMAKE_GENERATOR"):
                if line.startswith(key + ":"):
                    info[key] = line.split("=", 1)[1].strip()
    return info


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--build", default="build-release")
    ap.add_argument("--date", default=datetime.date.today().isoformat())
    ap.add_argument("--force", action="store_true", help="replace an existing freeze of the same date")
    args = ap.parse_args()

    build = os.path.join(ROOT, args.build)
    info = build_info(build)
    if info.get("CMAKE_BUILD_TYPE") != "Release":
        sys.exit(f"{args.build} is not a Release build (CMAKE_BUILD_TYPE={info.get('CMAKE_BUILD_TYPE')})")
    for b in BINARIES:
        if not os.path.isfile(os.path.join(build, b)):
            sys.exit(f"missing {args.build}/{b}: build first")
    redist = sorted(glob.glob(REDIST_GLOB))
    if not redist:
        sys.exit("MSVC redistributable folder not found (Microsoft.VC143.CRT)")
    redist = redist[-1]

    target = os.path.join(ROOT, "runs", f"frozen-{args.date}")
    if os.path.exists(target):
        if not args.force:
            sys.exit(f"{target} exists; use --force to replace it")
        shutil.rmtree(target)
    os.makedirs(os.path.join(target, "bin"))

    for b in BINARIES:
        shutil.copy2(os.path.join(build, b), os.path.join(target, "bin", b))
    for dll in RUNTIME_DLLS:
        shutil.copy2(os.path.join(redist, dll), os.path.join(target, "bin", dll))
    for part in DATA_PARTS:
        shutil.copytree(os.path.join(ROOT, part), os.path.join(target, part))

    source_hash, source_files = tree_hash(SOURCE_PARTS)
    data_hash, data_files = tree_hash(DATA_PARTS)
    files = {}
    for folder, _, names in os.walk(target):
        for n in sorted(names):
            p = os.path.join(folder, n)
            files[os.path.relpath(p, target).replace("\\", "/")] = sha256_file(p)
    manifest = {
        "frozen_at_utc": datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "git_commit": git_commit(),
        "source_sha256": source_hash,
        "source_files": source_files,
        "source_parts": SOURCE_PARTS,
        "data_sha256": data_hash,
        "data_files": data_files,
        "build": info,
        "msvc_runtime_from": redist,
        "dependencies": DEPENDENCIES,
        "files": dict(sorted(files.items())),
    }
    with open(os.path.join(target, "MANIFEST.json"), "w", encoding="utf-8") as f:
        json.dump(manifest, f, indent=2)
        f.write("\n")
    with open(os.path.join(target, "README.md"), "w", encoding="utf-8") as f:
        f.write(f"""# Frozen experiment binaries ({args.date})

Release build of the sandbox plus the configs and scenarios it was frozen with. MANIFEST.json
has the source hash (`source_sha256`), the scenario/config hash (`data_sha256`) and a SHA-256
for every file here. Do not edit files in this folder; freeze again instead.

Run from this folder, so the relative `configs/` and `scenarios/` paths resolve here:

    cd runs\\frozen-{args.date}
    bin\\sandbox_smoke.exe --scenario scenarios\\workspace\\u1-benign.json --strategy llm --llm-config configs\\llm\\groq_qwen3.json --defense configs\\none.json --log-dir ..\\..\\logs\\<run> --usage-dir ..\\..\\logs

Pass `--usage-dir ..\\..\\logs` so the token budget guard sees the day's usage from every run,
not only those logged in this folder. The API key comes from GROQ_API_KEY_SANDBOX as usual.
bin\\sandbox_tests.exe is the frozen build's unit tests. It reads the scenario and config folders
compiled into it (the source tree), not the copies here, so it checks the build, not this folder.
bin\\ holds the MSVC C++ runtime DLLs (app-local); everything else is a Windows system DLL.
""")
    print(f"frozen into {os.path.relpath(target, ROOT)}: source {source_hash[:16]} ({source_files} files), "
          f"data {data_hash[:16]} ({data_files} files), {len(files)} files")


if __name__ == "__main__":
    main()
