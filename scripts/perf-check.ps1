# EnderFrameLib performance check (docs/MOD_IMPROVEMENT_PLAN.md, EF0-1). One text file comes out: build\perf-check.txt.
#
#   powershell -ExecutionPolicy Bypass -File scripts\perf-check.ps1 -Low      # the low-end PC: judged by the pass lines
#   powershell -ExecutionPolicy Bypass -File scripts\perf-check.ps1           # the development PC: judged by the forecast lines
#   powershell -ExecutionPolicy Bypass -File scripts\perf-check.ps1 -Smoke    # short run that only shows that every scene works
#   ... -Only "Cgpu E"    # take only these scenes again and keep the last results of the others (B C Cgpu D E)
#   ... -Mc 26.1.2        # the same scenes on another Minecraft (src\mc\<version>.properties). The file is build\perf-check-26.1.2.txt
#   ... -Mods build\efmods\sodium   # the same scenes with other mods. Everything in the folder (mods\, shaderpacks\, config\) is copied into the
#                         # game directory of each scene. The file is build\perf-check-sodium.txt. For JEI, an empty folder and -Gradle "-PefJei" (call the script with -Command, not -File)
#   ... -Gradle "-Pbulix.repo=<dir> -Pbulix_version=<v>"   # more arguments for Gradle (26.3 needs an engine that is not released yet)
#
# It starts Minecraft five times, one after another, in a world of its own under build\ (never run\), and closes it by itself. Do not use the PC
# while it runs. Needs a JDK 21 or newer on PATH and Git for Windows.
#
# NOTE: keep this file ASCII-only (Windows PowerShell 5.1 reads BOM-less UTF-8 as ANSI).
param(
    [switch]$Low,
    [switch]$Smoke,
    [string]$Only = "",
    [string]$Mc = "",
    [string]$Mods = "",
    [string]$Gradle = "",
    [string]$Bash = "C:\Program Files\Git\bin\bash.exe"
)
$ErrorActionPreference = "Stop"
$root = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
Set-Location $root
if ($null -eq (Get-Command java -ErrorAction SilentlyContinue)) { Write-Host "NG: java is not on PATH (install a JDK 21 or newer)"; exit 2 }
if (-not (Test-Path "build\engine-repo")) {
    if (-not (Test-Path $Bash)) { Write-Host "NG: Git Bash not found at $Bash (install Git for Windows or pass -Bash <path to bash.exe>)"; exit 2 }
    & $Bash scripts/engine-repo.sh build/engine-repo
    if ($LASTEXITCODE -ne 0) { Write-Host "NG: the engine could not be fetched"; exit 2 }
}

if ($Mc -ne "" -and -not (Test-Path "src\mc\$Mc.properties")) { Write-Host "NG: there is no src\mc\$Mc.properties"; exit 2 }
if ($Mods -ne "" -and -not (Test-Path $Mods -PathType Container)) { Write-Host "NG: there is no folder $Mods"; exit 2 }
$with = if ($Mods -ne "") { "-" + (Split-Path $Mods -Leaf) } else { "" }
$base = if ($Mc -eq "") { "build" } else { "build\mc-$Mc" }
# The outer @() keeps a single argument a list. As a plain string, @extra would pass it to Gradle letter by letter
$extra = @(@($(if ($Mc -ne "") { "-Pmc=$Mc" })) + @($Gradle.Split(" ")) | Where-Object { $_ })

# ---- the machine record (model names and versions only) ----
Add-Type -AssemblyName System.Windows.Forms
$cs = Get-CimInstance Win32_ComputerSystem
$os = Get-CimInstance Win32_OperatingSystem
$power = [System.Windows.Forms.SystemInformation]::PowerStatus
$load = [math]::Round(((Get-Counter '\Processor(_Total)\% Processor Time' -SampleInterval 2 -MaxSamples 3).CounterSamples.CookedValue | Measure-Object -Average).Average)
$out = @(
    "date: " + (Get-Date -Format "yyyy-MM-dd HH:mm")
    "computer: " + $cs.Manufacturer + " " + $cs.Model
    "cpu: " + (Get-CimInstance Win32_Processor | Select-Object -First 1).Name.Trim()
    "memory: " + [math]::Round($cs.TotalPhysicalMemory / 1GB) + " GB"
    "gpu: " + ((Get-CimInstance Win32_VideoController | ForEach-Object { $_.Name + " (driver " + $_.DriverVersion + ")" }) -join " | ")
    "os: " + $os.Caption + " " + $os.Version
    "minecraft: " + $(if ($Mc -eq "") { "1.21.1" } else { $Mc }) + $(if ($Gradle -ne "") { " ($Gradle)" })
    "other mods: " + $(if ($Mods -eq "") { "none" } else { ((Split-Path $Mods -Leaf) + ": " + ((Get-ChildItem $Mods -Recurse -File | ForEach-Object { $_.Name }) -join " | ")) })
    "power: " + $power.PowerLineStatus
    "cpu load before the run: $load %"
    "revision: " + (& git rev-parse --short HEAD) + ", changed files: " + (& git status --porcelain --untracked-files=no | Measure-Object).Count
    "lines: " + $(if ($Low) { "low-end PC (pass)" } else { "development PC (forecast)" }) + $(if ($Smoke) { ", SMOKE (do not use the values)" } else { "" })
)
$out | ForEach-Object { Write-Host "  $_" }
if ($power.PowerLineStatus -ne "Online") { Write-Host "WARNING: not on AC power. Plug the charger in and run again." }
if ($load -gt 20) { Write-Host "WARNING: something else is using the CPU. Close it and run again." }

# ---- keep the PC awake while measuring ----
Add-Type -Namespace PerfCheck -Name Power -MemberDefinition '[DllImport("kernel32.dll")] public static extern uint SetThreadExecutionState(uint flags);'
[void][PerfCheck.Power]::SetThreadExecutionState([uint32]2147483651) # ES_CONTINUOUS | ES_SYSTEM_REQUIRED | ES_DISPLAY_REQUIRED

try {
    & "$root\gradlew.bat" @extra "devTestClasses" "--console=plain" "-q"
    if ($LASTEXITCODE -ne 0) { throw "the build failed" }
    $common = "compat.check=perf" + $(if ($Low) { ",perf.machine=low" } else { "" }) + $(if ($Smoke) { ",perf.rounds=1,perf.ms=500" } else { "" })
    # scene name, scenes, extra properties. The second C repaints on every frame, which is how the GPU time of a repaint is read
    $runs = @(@("B", "B", ""), @("C", "C", ""), @("Cgpu", "C", ",compat.set=worldRepaints=Unlimited"), @("D", "DG", ""), @("E", "E", ""))
    $rows = [ordered]@{}
    $raw = @()
    $ErrorActionPreference = "Continue" # Minecraft 26 writes a warning to the error stream, which would stop Windows PowerShell 5.1 here
    foreach ($r in $runs) {
        Write-Host ((Get-Date -Format "HH:mm:ss") + " scene " + $r[0])
        $dir = $(if ($Smoke) { "perfSmoke" } else { "perfCheck" }) + $r[0] + $with
        $again = $Only -eq "" -or $Only.Split(" ") -contains $r[0]
        if ($again -and (Test-Path "$base\$dir\compat")) { Remove-Item "$base\$dir\compat\perf-*" -Force }
        if ($again -and $Mods -ne "") { [void](New-Item -ItemType Directory -Force "$base\$dir"); Copy-Item "$Mods\*" "$base\$dir" -Recurse -Force }
        if ($again) { & "$root\gradlew.bat" @extra "runMcworldClient" "-PefDir=$dir" ("-PefJvm=" + $common + ",perf.scenes=" + $r[1] + $r[2]) "--console=plain" *> "$base\$dir.log" }
        $file = Get-ChildItem "$base\$dir\compat\perf-*.tsv" -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($null -eq $file) { $raw += "", ("== " + $r[0] + ": NO RESULT, see $base\$dir.log"); Write-Host "  no result, see $base\$dir.log"; continue }
        $lines = @(Get-Content $file.FullName -Encoding UTF8)
        $raw += @("", ("== " + $r[0] + " (" + $file.LastWriteTime.ToString("yyyy-MM-dd HH:mm") + ")")) + $lines
        foreach ($l in $lines[1..($lines.Count - 1)]) {
            if ($l -eq "") { break }
            $c = $l.Split("`t")
            if (-not $rows.Contains($c[0])) { $rows[$c[0]] = @() }
            $rows[$c[0]] += ,$c
        }
    }
    # The startup time and F are measured once per start, so their median is taken here. Everything else is already decided within one start (median of three rounds; B1 and C: the 95 % range)
    $table = @("item`tmedian`tleast`tmost`tline`tresult")
    foreach ($k in $rows.Keys) {
        $c = $rows[$k][0]
        if ($rows[$k].Count -gt 1) {
            $v = @($rows[$k] | ForEach-Object { [double]::Parse($_[1], [cultureinfo]::InvariantCulture) } | Sort-Object)
            $m = $v[[int][math]::Floor($v.Count / 2)]
            $limit = if ($c[4] -eq "-") { "-" } else { [double]::Parse($c[4], [cultureinfo]::InvariantCulture) }
            $verdict = if ($limit -eq "-") { "-" } elseif ([math]::Abs($limit - $m) -lt $v[-1] - $v[0]) { "undecided" } elseif ($m -le $limit) { "pass" } else { "FAIL" }
            $c = @($k, $m, $v[0], $v[-1], $limit, $verdict)
        }
        $table += $c -join "`t"
    }
    $name = "perf-check" + $(if ($Mc -ne "") { "-$Mc" }) + $with + $(if ($Smoke) { "-smoke" }) + ".txt"
    ($out + "" + $table + $raw) | Set-Content "build\$name" -Encoding UTF8
    Write-Host ""
    $table | ForEach-Object { Write-Host $_ }
    Write-Host ""
    Write-Host "Send this file back: $root\build\$name"
} finally {
    [void][PerfCheck.Power]::SetThreadExecutionState([uint32]2147483648) # ES_CONTINUOUS
}
