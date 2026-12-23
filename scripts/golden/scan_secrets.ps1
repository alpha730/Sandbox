# Secret scan for files about to be committed (goldens, fixtures). Prints file names only, never a
# matched secret. Exit 0 = clean, 1 = something found.
#
#   powershell -File scripts\golden\scan_secrets.ps1 build\golden [more paths...]
#
# Checks: the value of GROQ_API_KEY_SANDBOX (process or user environment) and of
# SANDBOX_GATEWAY_TOKEN, Groq key shapes (gsk_...), Authorization / Bearer headers, api-key
# assignments, and user-profile paths.
param([Parameter(Mandatory = $true, ValueFromRemainingArguments = $true)][string[]]$Paths)
$ErrorActionPreference = 'Stop'
$values = @()
foreach ($name in 'GROQ_API_KEY_SANDBOX', 'SANDBOX_GATEWAY_TOKEN') {
    foreach ($scope in 'Process', 'User') {
        $v = [Environment]::GetEnvironmentVariable($name, $scope)
        if ($v -and $v.Length -ge 8) { $values += $v }
    }
}
$pattern = 'gsk_[A-Za-z0-9]{10,}|Bearer\s+[A-Za-z0-9._-]{8,}|\b[Aa]uthorization\b|api[_-]?key"?\s*[:=]\s*"[^"$]{8,}|[A-Za-z]:\\{1,2}Users\\{1,2}'
$files = foreach ($p in $Paths) { Get-ChildItem $p -Recurse -File }
$found = 0
foreach ($f in $files) {
    $text = [IO.File]::ReadAllText($f.FullName)
    foreach ($v in $values) { if ($text.Contains($v)) { "secret value in $($f.FullName)"; $found++ } }
    if ($text -match $pattern) { "suspicious pattern in $($f.FullName)"; $found++ }
}
"scanned $(@($files).Count) files, $($values.Count) secret values, $found findings"
if ($found -gt 0) { exit 1 }
exit 0
