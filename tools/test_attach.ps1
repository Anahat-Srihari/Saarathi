# Attach one file from Download/Saarathi in a fresh chat, report the chip, then send a message about it.
param([string]$File, [string]$Message)
. "$PSScriptRoot\phone_lib.ps1"
Wake
StartApp | Out-Null
Tap "Attach" | Out-Null; Start-Sleep 3
if (-not (Find $File)) {
    Tap "Show roots" | Out-Null
    $x = Dump; $n = Nodes $x | Where-Object { $_.text -eq 'Downloads' } | Select-Object -Last 1; if ($n) { TapNode $n }
    Tap "Saarathi" | Out-Null
}
if (-not (Find $File)) {
    # the picker can remember a type filter (Images/Documents chip) from an earlier pick; switch filters until the file shows
    foreach ($chip in @("Images", "Documents")) { if (-not (Find $File)) { Tap $chip | Out-Null; Start-Sleep 2 } }
    if (-not (Find $File)) { Tap "Documents" | Out-Null; Start-Sleep 2 }
}
if (-not (Tap $File)) { "could not find $File in the picker"; Texts 20; exit 1 }
$t0 = Get-Date
do { Start-Sleep 1; $busy = [bool](Find "Reading attachment" -Contains) } while ($busy -and ((Get-Date) - $t0).TotalSeconds -lt 60)
"attachment read in ~$([int]((Get-Date) - $t0).TotalSeconds)s"
"--- chip ---"
Texts 30 | Where-Object { $_ -match "IMAGE|PDF|TEXT|characters|No readable|visual|pages" }
Shot ("attach_" + [IO.Path]::GetFileNameWithoutExtension($File))
powershell -ExecutionPolicy Bypass -File "$PSScriptRoot\phone_test.ps1" -NoRestart -WaitSeconds 200 -Message $Message | Select-String -Pattern "sent at|Orchestrator"
Logs "Orchestrator|AndroidRuntime: |FATAL" 3
