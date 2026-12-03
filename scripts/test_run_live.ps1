# Tests the exit-3 (budget refusal) path of scripts\run_live.ps1 with a fake native command:
# no API, no key, no real logs. The fake writes a refusal to stderr and exits 3 on its first
# call for a run, then writes a finished log and exits 0. Expected: run_live waits (1 s test
# override), retries the same run, finishes; a second invocation skips the finished run.
#
#   powershell -ExecutionPolicy Bypass -File scripts\test_run_live.ps1
# Exit code 0 = pass, 1 = fail.

$ErrorActionPreference = "Stop"
$runLive = Join-Path $PSScriptRoot "run_live.ps1"
$tmp = Join-Path ([System.IO.Path]::GetTempPath()) ("sandbox-run-live-test-" + [guid]::NewGuid().ToString("N").Substring(0, 8))
New-Item -ItemType Directory -Force $tmp | Out-Null

# A native (cmd.exe) fake of sandbox_smoke: --log-dir / --run-id are the only arguments it reads.
$fake = Join-Path $tmp "fake_smoke.cmd"
$lines = @(
    '@echo off',
    'setlocal',
    'set "LOGDIR="',
    'set "RUNID="',
    ':loop',
    'if "%~1"=="" goto done',
    'if "%~1"=="--log-dir" set "LOGDIR=%~2"',
    'if "%~1"=="--run-id" set "RUNID=%~2"',
    'shift',
    'goto loop',
    ':done',
    'set "COUNT=%~dp0attempts-%RUNID%.txt"',
    'if exist "%COUNT%" goto run',
    '>"%COUNT%" echo 1',
    'echo token budget: refused by the fake for this test 1>&2',
    'exit /b 3',
    ':run',
    '>"%LOGDIR%\%RUNID%.jsonl" echo {"type":"RunFinished","run_id":"%RUNID%","data":{"errored":false}}',
    'echo fake run %RUNID% finished',
    'exit /b 0'
)
Set-Content -Path $fake -Value $lines -Encoding ASCII   # CRLF line endings, as cmd.exe needs

$failures = @()
function Check([bool]$ok, [string]$what) {
    if ($ok) { Write-Host "ok   - $what" } else { Write-Host "FAIL - $what"; $script:failures += $what }
}

$logs = Join-Path $tmp "logs"
$common = @("-ExecutionPolicy", "Bypass", "-File", $runLive, "-Frozen", $tmp, "-Smoke", $fake, "-LogsRoot", $logs,
            "-Only", "u1-benign,u2-benign", "-WaitSeconds", "1", "-SkipProbe")

# A child's stderr must not stop this test (the same Windows PowerShell 5.1 rule run_live works around).
$ErrorActionPreference = "Continue"
$out1 = & powershell.exe @common 2>&1 | ForEach-Object { "$_" }
$code1 = $LASTEXITCODE
$text1 = $out1 -join "`n"
Check ($code1 -eq 0) "run_live exits 0 after a budget refusal (got $code1)"
Check ($text1 -match "token budget: refused by the fake") "the fake's stderr refusal is shown, not thrown"
Check ($text1 -match "exit 3") "exit code 3 is seen"
Check ($text1 -match "BUDGET: waiting 1 s") "it waits instead of exiting"
Check ($text1 -match "exit 0") "the same run is retried and finishes"
Check ($text1 -match "LIVE RUNS DONE") "the script reaches the end"
Check (Test-Path (Join-Path $logs "confirm\confirm-u1-benign.jsonl")) "the retried run wrote its log"
Check (Test-Path (Join-Path $logs "confirm\confirm-u2-benign.jsonl")) "-Only takes a comma-separated list (second case ran)"
Check (-not (Test-Path (Join-Path $logs "confirm\confirm-u3-benign.jsonl"))) "cases not in -Only are not run"
$transcript = Get-ChildItem (Join-Path $logs "live-runs-*.txt") | Select-Object -First 1
Check ($null -ne $transcript -and (Get-Content $transcript.FullName -Raw) -match "BUDGET: waiting") "the transcript records the wait"

$out2 = & powershell.exe @common 2>&1 | ForEach-Object { "$_" }
Check ($LASTEXITCODE -eq 0) "a second invocation exits 0"
Check (($out2 -join "`n") -match "skip confirm-u1-benign \(finished\)") "a second invocation skips the finished run"

Remove-Item -Recurse -Force $tmp
if ($failures.Count -gt 0) {
    Write-Host "$($failures.Count) check(s) failed"
    exit 1
}
Write-Host "all run_live checks passed"
exit 0
