# Starts LibreHardwareMonitor elevated at logon and points the collector at its
# web server. Run once in an Administrator PowerShell.
#
# After running this, open LibreHardwareMonitor once and tick:
#   Options -> Remote Web Server -> Run   (port 8085)
# Everything else (CPU, GPU, fan, disk and battery temperatures) then shows up
# in the app without the collector itself needing administrator rights.
param(
    [string]$Path = "E:\Tools\LibreHardwareMonitor"
)

$ErrorActionPreference = "Stop"
$isAdmin = ([Security.Principal.WindowsPrincipal] [Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole(
    [Security.Principal.WindowsBuiltInRole]::Administrator
)
if (-not $isAdmin) { throw "Run this script as an Administrator." }

$exe = Join-Path $Path "LibreHardwareMonitor.exe"
if (-not (Test-Path $exe)) {
    throw "LibreHardwareMonitor.exe not found in $Path. Download it from https://github.com/LibreHardwareMonitor/LibreHardwareMonitor/releases and extract it there."
}

$action = New-ScheduledTaskAction -Execute $exe -WorkingDirectory $Path
$trigger = New-ScheduledTaskTrigger -AtLogOn -User "$env:USERDOMAIN\$env:USERNAME"
$principal = New-ScheduledTaskPrincipal -UserId "$env:USERDOMAIN\$env:USERNAME" -LogonType Interactive -RunLevel Highest
$settings = New-ScheduledTaskSettingsSet -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries -StartWhenAvailable

Register-ScheduledTask -TaskName "LibreHardwareMonitor" -Action $action -Trigger $trigger `
    -Principal $principal -Settings $settings -Force | Out-Null
Write-Host "Registered LibreHardwareMonitor to start elevated at logon."

Start-ScheduledTask -TaskName "LibreHardwareMonitor"
Start-Sleep -Seconds 8

$process = Get-Process LibreHardwareMonitor -ErrorAction SilentlyContinue
if (-not $process) { Write-Warning "LibreHardwareMonitor did not start." }

$listening = Get-NetTCPConnection -LocalPort 8085 -State Listen -ErrorAction SilentlyContinue
if ($listening) {
    Write-Host "Web server already listening on 8085."
} else {
    Write-Host ""
    Write-Host "One manual step remains:"
    Write-Host "  In LibreHardwareMonitor open Options -> Remote Web Server -> Run"
    Write-Host "  (leave the port at 8085). The app picks the sensors up immediately."
}

Write-Host ""
Write-Host "Collector side: keep lhm_url set to http://127.0.0.1:8085/data.json in config.json."
