# Writes down what an ADAYO radio hears from its car, while you go through the list in docs/adayo.md.
#
#   powershell -ExecutionPolicy Bypass -File tools\adayo-record.ps1 192.168.1.20
#   powershell -ExecutionPolicy Bypass -File tools\adayo-record.ps1 -Serial <a device from "adb devices">
#
# The radio has to allow adb, over Wi-Fi (port 5555, or another one behind a colon) or USB. This only reads: nothing is
# installed, changed or sent to the car.
#
# The maker's service writes each packet of the car into Android's log. But it also writes the chassis number and the
# password of the Wi-Fi in there. So only the packets are kept, without the bytes for the chassis number and the key.
param(
    [Parameter(Position = 0)][string]$Address,
    [string]$Serial,
    # Goes on by itself after so many seconds, for those who have no hand free. 0 waits for Enter.
    [int]$Each = 0
)
$ErrorActionPreference = 'Stop'

# What the car was built with, in the order of the table HAS. The radio keeps these among its settings, by name.
$equipment = @'
VEHICLE_TYPE STARTSTOP WELCOME AUTOFOLD_MIRROR REAR_AC DRI_SEATHEAT PASS_SEATHEAT CHARGEBOOKING DISPLAY_RESOLUTION
DRI_SEATWIND PASS_SEATWIND DRI_SEATMASS PASS_SEATMASS IS_CONFIG FCW AEB IHC TSR SUNROOF SAS1 EPS1 AC2_CONFIGURE_EV_AC_TYPE
AC1_CONFIGURE_DUALSINGLE WINDOW_VOICE_CTRL PDC DVR PLG AQS BSD LDW IC2 OutsideAL VSP LRMIRROR_FOLDUNFOLD ADJHEADLAMPHEIGHT
CSTSwitch AC POWER_TYPE RLS BMS DrAL_RfAL Lantern_language_mode OSAL_MUSIC OSAL_switch Corner_lamp Personality_memory AVM1
PDC1_RADAR_NUMBER BT_KEY LCA DOW JRADAR1 BRM MIDDLE_HEAT MIDDLE_VTL RADAR SEATHEAT_1L SEATWIND_1L SEATHEAT_1R SEATWIND_1R
SEATHEAT_2L SEATWIND_2L SEATHEAT_2R SEATWIND_2R STEERINGWHEEL_HEAT AVM_FRAME_RATE LDP DAB
'@ -split '\s+'

# The packets that are kept, by their first byte, and which bytes of them are nobody's business.
$private = @{ '23' = @(); '25' = @(); '27' = @(); '2B' = 55..58; '2C' = @(); '2D' = 34..50; '2F' = @(); '30' = @(); '06' = @(); '07' = @() }

$adb = $env:ADB
if (-not $adb) { $adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe' }
if (-not (Test-Path $adb)) {
    $found = Get-Command adb -ErrorAction SilentlyContinue
    if (-not $found) { Write-Host 'adb was not found. Set the variable ADB to the path of adb.exe.'; exit 1 }
    $adb = $found.Source
}
if ($Address) {
    $Serial = if ($Address -match ':') { $Address } else { "${Address}:5555" }
    & $adb connect $Serial | Out-Host
}
if (-not $Serial) { Write-Host 'Which radio? Give its address, or -Serial and a name from "adb devices".'; exit 1 }

function Ask([string]$command) { @(& $adb -s $Serial shell $command) | ForEach-Object { $_.TrimEnd() } | Where-Object { $_ } }

if ("$(Ask 'echo here')" -ne 'here') { Write-Host "No answer from $Serial. Is adb allowed on the radio, and is it in the same network?"; exit 1 }

$folder = New-Item -ItemType Directory -Force (Join-Path $PSScriptRoot '..\radio-logs')
$file = Join-Path $folder.FullName "car-$(Get-Date -Format 'yyyyMMdd-HHmmss').txt"
$out = New-Object System.IO.StreamWriter($file, $false, (New-Object System.Text.UTF8Encoding $false))
$out.AutoFlush = $true

$out.WriteLine('# The radio')
foreach ($name in 'ro.product.manufacturer', 'ro.product.model', 'ro.build.version.release', 'ro.build.display.id', 'ro.build.customer.version', 'customer.id') {
    $out.WriteLine("$name = $(Ask "getprop $name")")
}
Ask 'pm list packages com.adayo' | ForEach-Object { $out.WriteLine($_) }
Ask 'dumpsys package com.adayo.canservice' | Where-Object { $_ -match 'version(Name|Code)=' } | ForEach-Object { $out.WriteLine("canservice $($_.Trim())") }
Ask 'ls /system/bin/su /system/xbin/su' | Where-Object { $_ -notmatch 'No such' } | ForEach-Object { $out.WriteLine("administrator rights through $_") }

$out.WriteLine('# What the car was built with')
$known = @{}
# No quotes around the condition: PowerShell would lose them on the way to adb.
$names = ($equipment | ForEach-Object { "\'$_\'" }) -join ','
Ask "content query --uri content://settings/system --projection name:value --where name\ in\ \($names\)" | ForEach-Object {
    if ($_ -match 'name=(\w+), value=(-?\d+)') { $known[$Matches[1]] = $Matches[2] }
}
for ($i = 0; $i -lt $equipment.Count; $i++) { if ($known.ContainsKey($equipment[$i])) { $out.WriteLine("HAS $i $($equipment[$i]) = $($known[$equipment[$i]])") } }

$steps = @(Get-Content -Encoding UTF8 (Join-Path $PSScriptRoot '..\docs\adayo.md') | Where-Object { $_ -match '^\d+\. ' })
$out.WriteLine('# The packets, each time one has changed. ">" goes to the car.')

$start = New-Object System.Diagnostics.ProcessStartInfo $adb, "-s $Serial logcat -v time -s CanService:D"
$start.UseShellExecute = $false
$start.RedirectStandardOutput = $true
$log = [System.Diagnostics.Process]::Start($start)

$last = @{}
$count = 0
function Keep([string]$line) {
    if ($line -notmatch '^(\S+ \S+) .*(receive|sendCommondDatas) CanData:\[([0-9A-Fa-f ,]+)\]') { return }
    $time = $Matches[1]
    $sent = $Matches[2] -ne 'receive'
    $bytes = @($Matches[3].ToUpper() -split '[ ,]+' | Where-Object { $_ })
    $kind = $bytes[0]
    if (-not $private.ContainsKey($kind)) { return }
    foreach ($at in $private[$kind]) { if ($at -lt $bytes.Count) { $bytes[$at] = '--' } }
    $text = $bytes -join ' '
    if (-not $sent -and $last[$kind] -eq $text) { return }
    $last[$kind] = $text
    $script:count++
    $out.WriteLine("$time $(if ($sent) { '> ' })$text")
}

$hands = $Each -eq 0 -and -not [Console]::IsInputRedirected
if (-not $hands -and $Each -eq 0) { $Each = 20 }
Write-Host ''
Write-Host "Recording into $file"
Write-Host $(if ($hands) { 'Enter goes on to the next step. What you type before it is written down as well. Esc ends.' } else { "Each step takes $Each seconds." })

try {
    $next = $log.StandardOutput.ReadLineAsync()
    :steps foreach ($step in $steps) {
        Write-Host ''
        Write-Host $step -ForegroundColor Cyan
        $out.WriteLine("# $step")
        $until = (Get-Date).AddSeconds($Each)
        $typed = ''
        $done = $false
        while (-not $done) {
            if ($next.Wait(50)) {
                if ($null -eq $next.Result) { Write-Host 'The radio has gone.'; break steps }
                Keep $next.Result
                $next = $log.StandardOutput.ReadLineAsync()
            }
            if (-not $hands) { $done = (Get-Date) -gt $until; continue }
            while (-not $done -and [Console]::KeyAvailable) {
                $key = [Console]::ReadKey($true)
                if ($key.Key -eq 'Escape') { break steps }
                if ($key.Key -eq 'Enter') { $done = $true }
                elseif ($key.Key -eq 'Backspace') { if ($typed) { $typed = $typed.Substring(0, $typed.Length - 1); Write-Host "`b `b" -NoNewline } }
                elseif ($key.KeyChar -ge ' ') { $typed += $key.KeyChar; Write-Host $key.KeyChar -NoNewline }
            }
        }
        if ($typed) { $out.WriteLine("# Note: $typed") }
    }
} finally {
    if (-not $log.HasExited) { $log.Kill() }
    $out.WriteLine('# End')
    $out.Close()
}

Write-Host ''
if ($count -eq 0) {
    Write-Host 'The radio did not write anything about the car into its log. Please use the report of OpenDashboard instead, see docs/adayo.md.'
} else {
    Write-Host "Done, $count changes are in $file"
}
