# Shared helpers for driving the phone over adb. Dot-source it:  . "$PSScriptRoot\phone_lib.ps1"
$adb = "C:\Android\Sdk\platform-tools\adb.exe"
$w = Join-Path $env:TEMP "saarathi_phone"; New-Item -ItemType Directory -Force $w | Out-Null
$shots = "F:\Claude CODE\Saarathi\tools\scripture-compiler\work\shots"; New-Item -ItemType Directory -Force $shots | Out-Null

function Dump() { & $adb shell uiautomator dump /sdcard/ui.xml | Out-Null; & $adb pull /sdcard/ui.xml "$w\ui.xml" 2>$null | Out-Null; [xml](Get-Content "$w\ui.xml" -Encoding UTF8) }
function Nodes($x) { $x.SelectNodes("//node") }
function Center($b) { $m = [regex]::Match([string]$b, '\[(\d+),(\d+)\]\[(\d+),(\d+)\]'); return @([int](([int]$m.Groups[1].Value + [int]$m.Groups[3].Value) / 2), [int](([int]$m.Groups[2].Value + [int]$m.Groups[4].Value) / 2)) }
function Find($t, [switch]$Contains) {
    $x = Dump
    if ($Contains) { Nodes $x | Where-Object { $_.text -like "*$t*" -or $_.'content-desc' -like "*$t*" } | Select-Object -First 1 }
    else { Nodes $x | Where-Object { $_.text -eq $t -or $_.'content-desc' -eq $t } | Select-Object -First 1 }
}
function TapNode($n) { $c = Center $n.bounds; & $adb shell input tap $c[0] $c[1]; Start-Sleep 2 }
function Tap($t, [switch]$Contains) { $n = if ($Contains) { Find $t -Contains } else { Find $t }; if (-not $n) { "  (not on screen: '$t')"; return $false }; TapNode $n; return $true }
function ScrollTo($t, [int]$max = 8) { for ($i = 0; $i -lt $max; $i++) { if (Find $t -Contains) { return $true }; & $adb shell input swipe 540 1900 540 800 400; Start-Sleep 1 }; return $false }
function Texts([int]$n = 40) { $x = Dump; Nodes $x | Where-Object { $_.text -ne '' } | ForEach-Object { $_.text.Substring(0, [Math]::Min(170, $_.text.Length)) } | Select-Object -First $n }
function Shot($name) { & $adb shell screencap -p /sdcard/s.png; & $adb pull /sdcard/s.png "$shots\$name.png" 2>$null | Out-Null; "  screenshot: $shots\$name.png" }
function Logs($pattern, [int]$n = 10) { & $adb logcat -d -v time > "$w\logcat.txt"; Get-Content "$w\logcat.txt" | Select-String -Pattern $pattern | ForEach-Object { $_.Line.Substring(0, [Math]::Min(240, $_.Line.Length)) } | Select-Object -Last $n }
function Wake() { & $adb shell svc power stayon usb; & $adb shell input keyevent KEYCODE_WAKEUP; & $adb shell wm dismiss-keyguard; & $adb shell cmd statusbar collapse }
function StartApp() {
    & $adb shell am force-stop com.saarathi.app; & $adb logcat -c
    & $adb shell am start -n com.saarathi.app/.MainActivity | Out-Null; Start-Sleep 10
    Tap "Don't Show Again" | Out-Null
    $t0 = Get-Date
    do { Start-Sleep 3; $ok = (Logs "primed" 1).Count -ge 1 } while (-not $ok -and ((Get-Date) - $t0).TotalSeconds -lt 120)
    "  app started, model ready: $ok"
}
function OpenMenu($item) { Tap "Menu" | Out-Null; Tap $item | Out-Null }
