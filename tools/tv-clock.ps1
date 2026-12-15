# Checks the TV's clock against this PC's and nudges the TV to set its time from the internet again.
# Read-only except for switching "automatic time" off and back on (which is what makes it re-check).
#   powershell -ExecutionPolicy Bypass -File tools\tv-clock.ps1        Log: tv-clock-log.txt

param([string]$Tv = "", [switch]$Reboot)
$root = Split-Path $PSScriptRoot -Parent
$log = Join-Path $root "tv-clock-log.txt"
"TV clock check $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')" | Set-Content -LiteralPath $log -Encoding UTF8
function Log([string]$s) { $s | Add-Content -LiteralPath $log -Encoding UTF8; Write-Host $s }

if (-not $Tv) { $f = Join-Path $PSScriptRoot "tv-address.txt"; if (Test-Path $f) { $Tv = (Get-Content $f -TotalCount 1).Trim() } }
if (-not $Tv) { Log "No TV address in tools\tv-address.txt"; exit 1 }
$adb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
& $adb connect $Tv 2>&1 | Out-Null
function Sh([string]$c) { ((& $adb -s $Tv shell $c 2>&1) -join "`n").Trim() }

function Compare-Clock {
    $tvEpoch = [long](Sh "date +%s")
    $pcEpoch = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
    $diff = $tvEpoch - $pcEpoch
    Log ("  TV:  {0}   ({1})" -f (Sh "date"), $tvEpoch)
    Log ("  PC:  {0}   ({1})" -f (Get-Date), $pcEpoch)
    Log ("  TV minus PC: {0:n0} s ({1:n1} hours)" -f $diff, ($diff / 3600))
    return $diff
}

Log "`nBefore:"
$before = Compare-Clock
Log "  auto_time=$(Sh 'settings get global auto_time')  auto_time_zone=$(Sh 'settings get global auto_time_zone')  timezone=$(Sh 'getprop persist.sys.timezone')"
Log "  ntp_server=$(Sh 'settings get global ntp_server')  uptime: $(Sh 'uptime')"
Log "`nNetwork time service:"
Log (Sh "dumpsys network_time_update_service | head -30")

if ([math]::Abs($before) -gt 60) {
    Log "`nAsking the TV to set its time from the internet again (automatic time off, then on) ..."
    Sh "settings put global auto_time 0" | Out-Null
    Start-Sleep -Seconds 2
    Sh "settings put global auto_time 1" | Out-Null
    Start-Sleep -Seconds 20
    Log "`nAfter:"
    $after = Compare-Clock
    if ([math]::Abs($after) -le 60) { Log "`nRESULT: FIXED (the TV's clock is right now)" }
    elseif ($Reboot) {
        # Android 9 keeps its last internet time for a day and won't ask again before that; a restart clears it.
        Log "`nStill wrong. Restarting the TV so it gets the time fresh (takes about 2 minutes) ..."
        & $adb -s $Tv reboot 2>&1 | Out-Null
        Start-Sleep -Seconds 50
        for ($i = 0; $i -lt 12; $i++) {
            & $adb connect $Tv 2>&1 | Out-Null
            if ((Sh "getprop sys.boot_completed") -eq "1") { break }
            Start-Sleep -Seconds 10
        }
        Start-Sleep -Seconds 30
        Log "`nAfter restart:"
        $after = Compare-Clock
        if ([math]::Abs($after) -le 60) { Log "`nRESULT: FIXED by restarting the TV" }
        else { Log "`nRESULT: STILL WRONG after a restart" }
    }
    else { Log "`nRESULT: STILL WRONG. Run tools\tv-clock-restart.cmd to restart the TV, which makes it get the time fresh." }
} else {
    Log "`nRESULT: OK (the TV's clock is right)"
}
