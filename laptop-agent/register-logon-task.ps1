# Registers the collector to start hidden at logon and restart itself if it exits.
# Run once in an Administrator PowerShell.
$ErrorActionPreference = "Stop"

$isAdmin = ([Security.Principal.WindowsPrincipal] [Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole(
    [Security.Principal.WindowsBuiltInRole]::Administrator
)
if (-not $isAdmin) { throw "Run this script as an Administrator." }

$here = $PSScriptRoot
$vbs = Join-Path $here "run-hidden.vbs"
if (-not (Test-Path $vbs)) { throw "Missing launcher: $vbs" }
if (-not (Test-Path (Join-Path $here "config.json"))) {
    Write-Warning "config.json not found - run the collector once first so it can generate one."
}

$user = "$env:USERDOMAIN\$env:USERNAME"
$vbsArg = '"' + $vbs + '"'
$action = New-ScheduledTaskAction -Execute "wscript.exe" -Argument $vbsArg -WorkingDirectory $here
$trigger = New-ScheduledTaskTrigger -AtLogOn -User $user
$principal = New-ScheduledTaskPrincipal -UserId $user -LogonType Interactive -RunLevel Limited
$settings = New-ScheduledTaskSettingsSet `
    -AllowStartIfOnBatteries `
    -DontStopIfGoingOnBatteries `
    -StartWhenAvailable `
    -ExecutionTimeLimit ([TimeSpan]::Zero)

Register-ScheduledTask -TaskName "LaptopMonitorUser" -Action $action -Trigger $trigger `
    -Principal $principal -Settings $settings -Force | Out-Null
Write-Host "Registered the LaptopMonitorUser task for $user."

# Allow the phone to reach the collector from the local subnet only.
$rule = Get-NetFirewallRule -DisplayName "Laptop Monitor" -ErrorAction SilentlyContinue
if (-not $rule) {
    New-NetFirewallRule -DisplayName "Laptop Monitor" -Direction Inbound -Action Allow `
        -Protocol TCP -LocalPort 8765 -Profile Private -RemoteAddress LocalSubnet | Out-Null
    Write-Host "Added a firewall rule for TCP 8765 on the private profile."
} else {
    Write-Host "Firewall rule already present."
}

Start-ScheduledTask -TaskName "LaptopMonitorUser"
Start-Sleep -Seconds 15

$conn = Get-NetTCPConnection -LocalPort 8765 -State Listen -ErrorAction SilentlyContinue
if ($conn) {
    Write-Host "Collector listening on 8765 (PID $($conn.OwningProcess))."
} else {
    Write-Warning "Collector is not listening yet; check collector.log."
}
try {
    $health = Invoke-RestMethod -Uri "http://127.0.0.1:8765/api/health" -TimeoutSec 15
    Write-Host "Health endpoint answered: ok=$($health.ok)"
} catch {
    Write-Warning "Health endpoint failed: $($_.Exception.Message)"
}
