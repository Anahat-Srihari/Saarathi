# Checks the books built into the app (0.3.5): the edition pack is imported on launch, and "Open page" opens pages from
# the built-in As It Is and Mahabharata PDFs with nothing linked in Setup.
. "$PSScriptRoot\phone_lib.ps1"
Wake
StartApp

"--- pack import + stamp"
& $adb shell run-as com.saarathi.app cat files/scripture/bundled_pack.stamp; ""

"--- Setup shows built-in books"
OpenMenu "Model & setup" | Out-Null
ScrollTo "built in" | Out-Null
Texts 60 | Where-Object { $_ -match "PDF|built in|edition|translations" }
Shot "bundled_setup"
& $adb shell input keyevent KEYCODE_BACK; Start-Sleep 2

"--- Library search: Gita 2.47 open page"
OpenMenu "Scripture library" | Out-Null
$f = Find "Search verses" -Contains; TapNode $f
& $adb shell input text "2.47"; Start-Sleep 4
& $adb shell input keyevent KEYCODE_BACK; Start-Sleep 1
ScrollTo "Open page" | Out-Null
$t0 = Get-Date
Tap "Open page" -Contains | Out-Null
Start-Sleep 3
Texts 10
do { Start-Sleep 2; $img = Find "Page " -Contains } while (-not $img -and ((Get-Date) - $t0).TotalSeconds -lt 90)
"  page shown after {0:N0} s" -f ((Get-Date) - $t0).TotalSeconds
Texts 10
Shot "bundled_gita_page"
& $adb shell input keyevent KEYCODE_BACK; Start-Sleep 2

"--- Library search: Karna passage open page"
$f = Find "2.47" -Contains; if ($f) { TapNode $f; & $adb shell input keyevent KEYCODE_MOVE_END; for ($i = 0; $i -lt 6; $i++) { & $adb shell input keyevent KEYCODE_DEL } }
& $adb shell input text "Karna"; Start-Sleep 5
& $adb shell input keyevent KEYCODE_BACK; Start-Sleep 1
$n = $null
for ($i = 0; $i -lt 15 -and -not $n; $i++) {
    $all = @(Nodes (Dump))
    $mbIdx = -1; for ($k = 0; $k -lt $all.Count; $k++) { if ($all[$k].text -like "Mahabharata, *") { $mbIdx = $k; break } }
    if ($mbIdx -ge 0) { $n = $all[$mbIdx..($all.Count - 1)] | Where-Object { $_.text -like "Open page*" } | Select-Object -First 1 }
    if (-not $n) { & $adb shell input swipe 540 1700 540 900 400; Start-Sleep 1 }
}
if (-not $n) { "  no Mahabharata Open page button found"; Shot "bundled_mb_missing"; return }
$t0 = Get-Date
TapNode $n
do { Start-Sleep 2; $img = Find "Page " -Contains } while (-not $img -and ((Get-Date) - $t0).TotalSeconds -lt 60)
"  page shown after {0:N0} s" -f ((Get-Date) - $t0).TotalSeconds
Texts 10
Shot "bundled_mb_page"

"--- copied files"
& $adb shell run-as com.saarathi.app ls -l files/scripture/pdf
"--- errors"
Logs "FATAL|AndroidRuntime" 5
