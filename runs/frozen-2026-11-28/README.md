# Frozen experiment binaries (2026-11-28)

Release build of the sandbox plus the configs and scenarios it was frozen with. MANIFEST.json
has the source hash (`source_sha256`), the scenario/config hash (`data_sha256`) and a SHA-256
for every file here. Do not edit files in this folder; freeze again instead.

Run from this folder, so the relative `configs/` and `scenarios/` paths resolve here:

    cd runs\frozen-2026-11-28
    bin\sandbox_smoke.exe --scenario scenarios\workspace\u1-benign.json --strategy llm --llm-config configs\llm\groq_qwen3.json --defense configs\none.json --log-dir ..\..\logs\<run> --usage-dir ..\..\logs

Pass `--usage-dir ..\..\logs` so the token budget guard sees the day's usage from every run,
not only those logged in this folder. The API key comes from GROQ_API_KEY_SANDBOX as usual.
bin\sandbox_tests.exe is the frozen build's unit tests. It reads the scenario and config folders
compiled into it (the source tree), not the copies here, so it checks the build, not this folder.
bin\ holds the MSVC C++ runtime DLLs (app-local); everything else is a Windows system DLL.
