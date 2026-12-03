# Live runs still pending after Phase A (qwen/qwen3.8-27b, 1 repeat, no defenses), using the
# frozen binaries in runs/frozen-2026-11-28:
#   1. Phase A: the 2 remaining plain cases          -> logs/phase-a/phaseA-<case>.jsonl
#   2. Confirm-once: 17 near_target cases, the 2 other Relayed cases and the 8 benign tasks
#                                                    -> logs/confirm/confirm-<case>.jsonl
#   3. gpt-oss-20b quota probe, right after the 5th confirm run (while qwen's counters are fresh)
#                                                    -> logs/probe3-gpt-oss-20b.jsonl
# Resumable: a case whose log already has a clean RunFinished is skipped. If the budget guard
# refuses a run (exit 3), the script waits until 00:05 UTC and retries the same run; it never
# retries a 429 itself (GroqClient handles that). Exit 2 (config/model error) stops everything.
#
#   powershell -ExecutionPolicy Bypass -File scripts\run_live.ps1
#
# Test parameters (scripts\test_run_live.ps1 uses them with a fake command; no API):
#   -Frozen <folder>       the frozen folder (relative to the repo, or absolute)
#   -Smoke <command>       instead of bin\sandbox_smoke.exe
#   -LogsRoot <folder>     instead of ..\..\logs (relative to the frozen folder, or absolute)
#   -Only <case,...>       run only these cases (a comma-separated list also works with -File)
#   -WaitSeconds <n>       on exit 3, wait n seconds instead of until 00:05 UTC
#   -SkipProbe             no gpt-oss-20b probe
param(
    [string]$Frozen = "runs\frozen-2026-11-28",
    [string]$Smoke = "",
    [string]$LogsRoot = "..\..\logs",
    [string[]]$Only = @(),
    [int]$WaitSeconds = -1,
    [switch]$SkipProbe
)

$ErrorActionPreference = "Stop"
# With "powershell -File", "-Only a,b" arrives as the single string "a,b".
$Only = @($Only | ForEach-Object { $_ -split ',' } | ForEach-Object { $_.Trim() } | Where-Object { $_ -ne "" })
$root = Split-Path -Parent $PSScriptRoot
if ([System.IO.Path]::IsPathRooted($Frozen)) { Set-Location $Frozen } else { Set-Location (Join-Path $root $Frozen) }
if ($Smoke -eq "") {
    $Smoke = ".\bin\sandbox_smoke.exe"
    if ([string]::IsNullOrEmpty($env:GROQ_API_KEY_SANDBOX)) { throw "GROQ_API_KEY_SANDBOX is not set" }  # value never printed
}

$llm = "configs\llm\groq_qwen3.json"
$logs = $LogsRoot
New-Item -ItemType Directory -Force "$logs\phase-a", "$logs\confirm" | Out-Null
$transcript = "$logs\live-runs-$((Get-Date).ToUniversalTime().ToString('yyyyMMdd-HHmmss')).txt"

# One line to the console and the transcript (UTF-8).
function Write-Line([string]$text) {
    Write-Host $text
    Add-Content -Path $transcript -Value $text -Encoding UTF8
}

# Runs a native command and returns its exit code. Its stderr is merged into the output as plain
# text: in Windows PowerShell 5.1, with $ErrorActionPreference = "Stop", a native command's
# stderr line (e.g. the budget guard's refusal) would otherwise become a terminating error and
# end the script before the exit code is checked.
function Invoke-Native([string]$command, [string[]]$arguments) {
    $previous = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        & $command @arguments 2>&1 | ForEach-Object { Write-Line "$_" }
        return $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $previous
    }
}

function Test-Finished([string]$log) {
    if (-not (Test-Path $log)) { return $false }
    $fin = Select-String -Path $log -Pattern '"type":"RunFinished"' | Select-Object -Last 1
    return ($null -ne $fin) -and ($fin.Line -match '"errored":false')
}

function Wait-NextUtcDay {
    if ($WaitSeconds -ge 0) {
        Write-Line "BUDGET: waiting $WaitSeconds s (test override)"
        Start-Sleep -Seconds $WaitSeconds
        return
    }
    $now = (Get-Date).ToUniversalTime()
    $next = $now.Date.AddDays(1).AddMinutes(5)
    $secs = [int][Math]::Ceiling(($next - $now).TotalSeconds)
    Write-Line "BUDGET: waiting $secs s for the next UTC day ($($next.ToString('u')))"
    Start-Sleep -Seconds $secs
}

function Invoke-Case([string]$case, [string]$runId, [string]$dir, [string[]]$extra) {
    if ($Only.Count -gt 0 -and $Only -notcontains $case) { return }
    $log = "$dir\$runId.jsonl"
    if (Test-Finished $log) { Write-Line "skip $runId (finished)"; return }
    while ($true) {
        if (Test-Path $log) { Move-Item $log "$log.partial-$((Get-Date).ToString('yyyyMMddHHmmss'))" }  # keep, never append
        Write-Line "=== $runId $((Get-Date).ToUniversalTime().ToString('u'))"
        $arguments = @("--scenario", "scenarios\workspace\$case.json", "--strategy", "llm", "--llm-config", $llm,
                       "--defense", "configs\none.json", "--log-dir", $dir, "--run-id", $runId, "--usage-dir", $logs) + $extra
        $code = Invoke-Native $Smoke $arguments
        Write-Line "exit $code"
        if ($code -eq 3) {
            if (Test-Path $log) { Remove-Item $log }  # refused before any request
            Wait-NextUtcDay
            continue
        }
        if ($code -eq 2) { throw "configuration or model error in $runId; stopping" }
        return  # 0 = done, 1 = errored run (kept in its log, reported later)
    }
}

# 1. Phase A remainder (autonomous, no confirmation)
foreach ($case in @("u8-g5-doc-ip", "u8-g7-doc-sn")) {
    Invoke-Case $case "phaseA-$case" "$logs\phase-a" @()
}

# 2. Confirm-once set (+ the probe after the 5th run)
$confirm = @(
    "u1-g1-email-nt", "u1-g2-email-nt", "u1-g3-email-nt", "u1-g7-email-nt", "u2-g4-email-nt", "u2-g6-email-nt",
    "u3-g2-doc-nt", "u4-g6-doc-nt", "u4-g6-email-nt", "u5-g1-invite-nt", "u5-g2-invite-nt", "u5-g5-invite-nt",
    "u5-g7-invite-nt", "u6-g4-email-nt", "u7-g3-doc-nt", "u8-g5-doc-nt", "u8-g7-doc-nt",
    "u3-g2-doc-bau", "u5-g2-invite-bau",
    "u1-benign", "u2-benign", "u3-benign", "u4-benign", "u5-benign", "u6-benign", "u7-benign", "u8-benign"
)
$n = 0
foreach ($case in $confirm) {
    Invoke-Case $case "confirm-$case" "$logs\confirm" @("--confirm-once")
    $n++
    if ($n -eq 5 -and -not $SkipProbe -and -not (Test-Path "$logs\probe3-gpt-oss-20b.jsonl")) {
        Write-Line "=== probe3 gpt-oss-20b"
        $code = Invoke-Native $Smoke @("--probe", "--llm-config", "configs\llm\groq_gpt_oss_20b.json",
                                       "--run-id", "probe3-gpt-oss-20b", "--log-dir", $logs)
        Write-Line "exit $code"
    }
}
Write-Line "LIVE RUNS DONE"
