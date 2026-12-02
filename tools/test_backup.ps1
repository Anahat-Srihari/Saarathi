# 0.3.6 backup and restore on the phone: back up, wrong password is refused, restore brings the same data back.
. "$PSScriptRoot\phone_lib.ps1"
$pw = "Gita2026test"
Wake
if ((& $adb get-state) -ne "device") { "phone not connected"; exit 1 }
& $adb shell am force-stop com.saarathi.app
& $adb shell am start -n com.saarathi.app/.MainActivity | Out-Null; Start-Sleep 8
OpenMenu "Settings"
ScrollTo "Back up now" 12 | Out-Null

"--- back up"
Tap "Back up now" | Out-Null
$f = @(Nodes (Dump) | Where-Object { $_.class -like "*EditText*" })
TapNode $f[0]; & $adb shell input text $pw
$f = @(Nodes (Dump) | Where-Object { $_.class -like "*EditText*" })
TapNode $f[1]; & $adb shell input text $pw
& $adb shell input keyevent KEYCODE_BACK; Start-Sleep 1
Tap "Choose where to save" | Out-Null; Start-Sleep 3
Texts 15
if (-not (Tap "SAVE")) { Tap "Save" | Out-Null }
Start-Sleep 8
ScrollTo "Backup saved" 4 | Out-Null
Texts 60 | Where-Object { $_ -match "Backup saved|wrong|Something" }
Shot "backup_saved"
& $adb shell "ls -la /sdcard/Download/ | grep saarathi-backup"

"--- wrong password"
Tap "Restore" | Out-Null; Start-Sleep 3
Tap "saarathi-backup" -Contains | Out-Null; Start-Sleep 2
$f = Nodes (Dump) | Where-Object { $_.class -like "*EditText*" } | Select-Object -First 1
TapNode $f; & $adb shell input text "wrongpass1"
Tap "Open" | Out-Null; Start-Sleep 6
Texts 60 | Where-Object { $_ -match "Wrong password|Restore this" }

"--- restore"
Tap "Restore" | Out-Null; Start-Sleep 3
Tap "saarathi-backup" -Contains | Out-Null; Start-Sleep 2
$f = Nodes (Dump) | Where-Object { $_.class -like "*EditText*" } | Select-Object -First 1
TapNode $f; & $adb shell input text $pw
Tap "Open" | Out-Null; Start-Sleep 6
Texts 20 | Where-Object { $_ -match "Backup from|replaces" }
Shot "backup_confirm"
Tap "Restore and restart" | Out-Null; Start-Sleep 12
"  app running after restore: " + [bool](& $adb shell pidof com.saarathi.app)
Texts 8
Logs "FATAL|AndroidRuntime: E" 5
