# Verifies Daily Wisdom scheduling: the queued job targets the chosen hour, and running it posts a notification
# and queues the next one.
. "$PSScriptRoot\phone_lib.ps1"
function DailyJobs() {
    & $adb shell "dumpsys jobscheduler" > "$w\jobs.txt"
    $lines = Get-Content "$w\jobs.txt"
    $out = @()
    for ($i = 0; $i -lt $lines.Count; $i++) {
        if ($lines[$i] -match "JOB androidx\.work\.systemjobscheduler:u0a\d+/(\d+):.*DailyWisdomWorker.*com\.saarathi\.app") {
            $id = $Matches[1]
            $lat = ($lines[$i..([Math]::Min($i + 40, $lines.Count - 1))] | Where-Object { $_ -match "Minimum latency" } | Select-Object -First 1)
            $out += [pscustomobject]@{ Id = $id; Latency = ("$lat").Trim() }
        }
    }
    $out
}
Wake
& $adb shell pm grant com.saarathi.app android.permission.POST_NOTIFICATIONS
StartApp | Out-Null
Start-Sleep 3
"now: " + (& $adb shell date)
"--- queued Daily Wisdom jobs ---"
$jobs = @(DailyJobs); $jobs | Format-Table -AutoSize | Out-String
if ($jobs.Count -eq 0) { "no Daily Wisdom job queued"; exit 1 }
$id = $jobs[0].Id
"--- running job $id now ---"
& $adb logcat -c
& $adb shell cmd jobscheduler run -f com.saarathi.app $id
Start-Sleep 8
& $adb shell "dumpsys notification --noredact" | Select-String -Pattern "pkg=com.saarathi.app|android.title=|android.text=" | Select-Object -First 4 | ForEach-Object { $_.Line.Trim().Substring(0, [Math]::Min(180, $_.Line.Trim().Length)) }
"--- queued after the run ---"
@(DailyJobs) | Format-Table -AutoSize | Out-String
Logs "WM-|DailyWisdom|AndroidRuntime: E" 6
