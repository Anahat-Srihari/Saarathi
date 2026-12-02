# Run a few named UI steps and print what is on screen afterwards. Usage: test_step.ps1 -Do "OpenSetup"
param([string]$Do)
. "$PSScriptRoot\phone_lib.ps1"
Wake
switch ($Do) {
    "OpenSetup"      { OpenMenu "Model & setup"; ScrollTo "Import edition pack" | Out-Null }
    "TapImportPack"  { Tap "Import edition pack (.json)" | Out-Null; Start-Sleep 3 }
    "TapLinkGita"    { ScrollTo "Link Gita PDF" | Out-Null; Tap "Link Gita PDF" | Out-Null; Start-Sleep 3 }
    "TapLinkMb"      { ScrollTo "Link Mahabharata PDF" | Out-Null; Tap "Link Mahabharata PDF" | Out-Null; Start-Sleep 3 }
    "TapImportModel" { Tap "Import .gguf" | Out-Null; Start-Sleep 3 }
    default          { }
}
"--- on screen ---"
Texts 45
