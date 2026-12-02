# Imports a GGUF model through Setup -> Import .gguf and the system file picker, then checks it loads.
param([string]$File = "gemma-3-1b-it-Q4_K_M.gguf")
. "$PSScriptRoot\phone_lib.ps1"
Wake
StartApp | Out-Null
OpenMenu "Model & setup"; Start-Sleep 2
Tap "Import .gguf" | Out-Null; Start-Sleep 3
if (-not (Find $File)) {
    Tap "Show roots" | Out-Null
    $x = Dump; $n = Nodes $x | Where-Object { $_.text -eq 'Downloads' } | Select-Object -Last 1; if ($n) { TapNode $n }
    Tap "Saarathi" | Out-Null
}
if (-not (Find $File)) { "picker does not show $File"; Texts 25; Shot "model_picker"; exit 1 }
$t0 = Get-Date
Tap $File | Out-Null
"--- copying ---"
$last = ""
do {
    Start-Sleep 5
    $t = Texts 60
    $p = ($t | Where-Object { $_ -match "^Copying" } | Select-Object -First 1)
    if ($p -and $p -ne $last) { "  $p"; $last = $p }
    $failed = $t | Where-Object { $_ -match "Not enough|not a GGUF|Could not|failed" }
} while ($p -and -not $failed -and ((Get-Date) - $t0).TotalSeconds -lt 600)
"import finished after $([int]((Get-Date) - $t0).TotalSeconds)s"
if ($failed) { "FAILED: $failed" }
Texts 60 | Where-Object { $_ -match "gguf|GB|Ready|Not loaded|Loading|RAM is free|needs about" }
Tap "Load model" | Out-Null
$t1 = Get-Date
do { Start-Sleep 3; $ready = Texts 60 | Where-Object { $_ -match "^Ready:" } } while (-not $ready -and ((Get-Date) - $t1).TotalSeconds -lt 90)
"after Load model: $ready"
Shot "model_imported"
