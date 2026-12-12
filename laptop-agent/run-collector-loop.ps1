# Restarts the collector if it exits. Started hidden by the logon task.
$here = $PSScriptRoot
$python = Join-Path $here ".venv\Scripts\python.exe"
$entry = Join-Path $here "run.py"
while ($true) {
    $listening = Get-NetTCPConnection -LocalPort 8765 -State Listen -ErrorAction SilentlyContinue
    if (-not $listening) {
        & $python $entry
    }
    Start-Sleep -Seconds 5
}
