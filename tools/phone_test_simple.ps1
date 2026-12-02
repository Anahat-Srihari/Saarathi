# Checks the 0.3.1 "In simple words" cards on the phone: Daily Wisdom screen and a chat reply. Saves screenshots.
$adb = "C:\Android\Sdk\platform-tools\adb.exe"
$w = Join-Path $env:TEMP "saarathi_phone"; New-Item -ItemType Directory -Force $w | Out-Null
$shots = "F:\Claude CODE\Saarathi\tools\scripture-compiler\work\shots"; New-Item -ItemType Directory -Force $shots | Out-Null
function Dump() { & $adb shell uiautomator dump /sdcard/ui.xml | Out-Null; & $adb pull /sdcard/ui.xml "$w\ui.xml" | Out-Null; [xml](Get-Content "$w\ui.xml" -Encoding UTF8) }
function Nodes($x) { $x.SelectNodes("//node") }
function Center($b) { $m = [regex]::Match([string]$b, '\[(\d+),(\d+)\]\[(\d+),(\d+)\]'); return @([int](([int]$m.Groups[1].Value + [int]$m.Groups[3].Value) / 2), [int](([int]$m.Groups[2].Value + [int]$m.Groups[4].Value) / 2)) }
function TapText($t) { $x = Dump; $n = Nodes $x | Where-Object { $_.text -eq $t -or $_.'content-desc' -eq $t } | Select-Object -First 1; if (-not $n) { "  (no node '$t')"; return }; $c = Center $n.bounds; & $adb shell input tap $c[0] $c[1]; Start-Sleep 2 }
function Shot($name) { & $adb shell screencap -p /sdcard/s.png; & $adb pull /sdcard/s.png "$shots\$name.png" | Out-Null; "  screenshot: $shots\$name.png" }
function Texts() { $x = Dump; Nodes $x | Where-Object { $_.text -ne '' } | ForEach-Object { $_.text.Substring(0, [Math]::Min(160, $_.text.Length)) } }

& $adb shell svc power stayon usb; & $adb shell input keyevent KEYCODE_WAKEUP; & $adb shell wm dismiss-keyguard
& $adb shell am force-stop com.saarathi.app; & $adb logcat -c
& $adb shell am start -n com.saarathi.app/.MainActivity | Out-Null; Start-Sleep 12
TapText "Don't Show Again" | Out-Null
$t0 = Get-Date
do { Start-Sleep 3; & $adb logcat -d -v time > "$w\logcat.txt"; $ok = (Select-String -Path "$w\logcat.txt" -Pattern "primed").Count -ge 1 } while (-not $ok -and ((Get-Date) - $t0).TotalSeconds -lt 120)
"model ready: $ok after $([int]((Get-Date) - $t0).TotalSeconds)s"
Select-String -Path "$w\logcat.txt" -Pattern "installing scripture.db" | ForEach-Object { "  " + $_.Line.Substring(0, [Math]::Min(160, $_.Line.Length)) }

"=== Daily Wisdom ==="
TapText "Menu" | Out-Null; TapText "Today's verse" | Out-Null; Start-Sleep 2
Texts | Select-Object -First 14
Shot "daily_wisdom"
& $adb shell input keyevent KEYCODE_BACK; Start-Sleep 2

"=== Chat ==="
powershell -ExecutionPolicy Bypass -File "$PSScriptRoot\phone_test.ps1" -NoRestart -WaitSeconds 150 -Message "Krishna, I keep worrying about the results of my exams" | Select-String -Pattern "sent at|Orchestrator"
Start-Sleep 2
# scroll so the verse card under the reply is on screen
& $adb shell input swipe 540 1700 540 900 500; Start-Sleep 2
Texts | Select-Object -Last 16
Shot "chat_card"
