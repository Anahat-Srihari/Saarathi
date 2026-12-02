# Testing pass 1: the whole chat path with every radio off.
. "$PSScriptRoot\phone_lib.ps1"
Wake
"--- before ---"
& $adb shell settings get global airplane_mode_on
& $adb shell cmd connectivity airplane-mode enable
Start-Sleep 4
"--- airplane mode on ---"
& $adb shell settings get global airplane_mode_on
& $adb shell "dumpsys connectivity | grep -m1 -E 'Active default network|activeNetwork'"
& $adb shell "ping -c 1 -W 2 8.8.8.8 >/dev/null 2>&1 && echo NETWORK-REACHABLE || echo no-network"
"--- cold start + chat ---"
StartApp
powershell -ExecutionPolicy Bypass -File "$PSScriptRoot\phone_test.ps1" -NoRestart -WaitSeconds 150 -Message "Krishna, I feel nervous about a job interview tomorrow" | Select-String -Pattern "sent at|Orchestrator"
Shot "airplane_chat"
"--- app network permission ---"
& $adb shell "dumpsys package com.saarathi.app | grep -i -E 'android.permission.INTERNET|ACCESS_NETWORK_STATE' || echo 'no INTERNET or network-state permission granted'"
"--- socket use by the app ---"
$p = (& $adb shell pidof com.saarathi.app).Trim()
& $adb shell "cat /proc/$p/net/tcp6 /proc/$p/net/tcp 2>/dev/null | wc -l"
& $adb shell cmd connectivity airplane-mode disable
Start-Sleep 3
"--- airplane mode restored ---"
& $adb shell settings get global airplane_mode_on
