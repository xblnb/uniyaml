# Lightweight precompile launcher for UniYAML.
#
#   .\tools\precompile.ps1 -Instance "D:\instances\my-pack"
#   .\tools\precompile.ps1 -Instance "..." -DryRun        # print the argfile, run nothing
#   .\tools\precompile.ps1 -Instance "..." -MaxHeapMb 4096
#
# What it does: read the NeoForge profile the player already installed
# (versions/neoforge-*/neoforge-*.json), assemble its libraries into a classpath,
# write a Java @argfile, and start the *server* launch target with the precompile
# switch. No client, no window, no assets - the game logs go straight to this
# console (stdio is inherited, nothing is captured or rewritten).
#
# Hardening (a headless server is a real JVM, so treat it like one):
#   * heap: auto-sized from free RAM (2-8 GB) unless -MaxHeapMb is given;
#   * OOM: -XX:+ExitOnOutOfMemoryError so a bad pack dies with a clear exit code
#     instead of thrashing swap for minutes;
#   * saves: the world lives in <instance>\.uniyaml-precompile and is deleted
#     afterwards (--universe/--world are vanilla server arguments), so the
#     player's saves are never touched;
#   * eula.txt: created only if missing, and removed again when we created it.
#
# ASCII-only on purpose: Windows PowerShell reads BOM-less scripts as ANSI.

param(
    [Parameter(Mandatory = $true)][string]$Instance,
    [string]$Version = '',
    [string]$Java = '',
    [int]$MaxHeapMb = 0,
    [switch]$KeepWorld,
    [switch]$DryRun
)
$ErrorActionPreference = 'Stop'

function Fail([string]$message) {
    Write-Host "precompile: $message" -ForegroundColor Red
    exit 1
}

$instanceDir = (Resolve-Path -LiteralPath $Instance).Path
$versionsDir = Join-Path $instanceDir 'versions'
if (-not (Test-Path $versionsDir)) {
    Fail "no versions/ directory in $instanceDir (is this a Minecraft instance?)"
}

# Pick the NeoForge profile the player actually installed.
$profile = $null
if ($Version -ne '') {
    $json = Join-Path $versionsDir "$Version\$Version.json"
    if (-not (Test-Path $json)) { Fail "version profile not found: $json" }
    $profile = Get-Item $json
} else {
    $candidates = Get-ChildItem $versionsDir -Directory |
        Where-Object { $_.Name -like 'neoforge*' -or $_.Name -like 'forge*' } |
        Sort-Object Name -Descending
    if ($candidates.Count -eq 0) {
        Fail "no neoforge*/forge* profile under $versionsDir (install NeoForge first)"
    }
    $profile = Get-ChildItem $candidates[0].FullName -Filter '*.json' | Select-Object -First 1
    if (-not $profile) { Fail "profile json missing in $($candidates[0].FullName)" }
}

$data = Get-Content $profile.FullName -Raw | ConvertFrom-Json
$mainClass = $data.mainClass
if (-not $mainClass) { Fail "profile has no mainClass: $($profile.FullName)" }

$librariesDir = Join-Path $instanceDir 'libraries'
$classpath = New-Object System.Collections.Generic.List[string]
foreach ($library in $data.libraries) {
    $artifact = $null
    if ($library.downloads -and $library.downloads.artifact) {
        $artifact = $library.downloads.artifact.path
    }
    if (-not $artifact -and $library.name) {
        # group:artifact:version[:classifier] -> group/artifact/version/artifact-version[-classifier].jar
        $parts = $library.name.Split(':')
        if ($parts.Count -ge 3) {
            $artifact = ($parts[0].Replace('.', '/')) + '/' + $parts[1] + '/' + $parts[2] + '/' +
                $parts[1] + '-' + $parts[2] + '.jar'
        }
    }
    if (-not $artifact) { continue }
    $full = Join-Path $librariesDir $artifact
    if (Test-Path $full) { $classpath.Add($full) }
}

if ($classpath.Count -eq 0) {
    Fail "no libraries resolved from $($profile.FullName); run the vanilla launcher once so it downloads them"
}

# ---- heap: 2-8 GB, from free physical RAM (a 60-mod pack needs headroom) ----
if ($MaxHeapMb -le 0) {
    $freeMb = 0
    try {
        $os = Get-CimInstance Win32_OperatingSystem -ErrorAction Stop
        $freeMb = [int]($os.FreePhysicalMemory / 1KB)
    } catch {
        $freeMb = 0
    }
    if ($freeMb -le 0) {
        $MaxHeapMb = 2048
    } else {
        $MaxHeapMb = [int]([math]::Min(8192, [math]::Max(2048, $freeMb / 3)))
    }
}

$separator = ';'
$classpathText = [string]::Join($separator, $classpath)

function Expand-Placeholders([string]$text) {
    $result = $text
    $result = $result.Replace('${classpath_separator}', $separator)
    $result = $result.Replace('${library_directory}', $librariesDir)
    $result = $result.Replace('${version_name}', $data.id)
    $result = $result.Replace('${game_directory}', $instanceDir)
    $result = $result.Replace('${assets_root}', (Join-Path $instanceDir 'assets'))
    $result = $result.Replace('${assets_index_name}', [string]$data.assetIndex.id)
    return $result
}

# JVM arguments from the profile, minus client-only placeholders we cannot resolve.
$jvm = New-Object System.Collections.Generic.List[string]
if ($data.arguments -and $data.arguments.jvm) {
    foreach ($arg in $data.arguments.jvm) {
        $expanded = Expand-Placeholders ([string]$arg)
        if ($expanded -match '\$\{') { continue }
        $jvm.Add($expanded)
    }
}

# ---- world isolation: throwaway universe directory ----
$universeDir = Join-Path $instanceDir '.uniyaml-precompile'
$eulaPath = Join-Path $instanceDir 'eula.txt'
$createdEula = -not (Test-Path $eulaPath)
if (-not $DryRun) {
    if ($createdEula) {
        Set-Content -LiteralPath $eulaPath -Value 'eula=true' -Encoding ASCII
    }
    if (-not (Test-Path $universeDir)) {
        New-Item -ItemType Directory -Path $universeDir | Out-Null
    }
    # flat world, no structures: we never look at the world, only at the data reload
    $properties = @(
        'level-type=minecraft\:flat',
        'generate-structures=false',
        'spawn-protection=0',
        'online-mode=false',
        'sync-chunk-writes=false',
        'max-tick-time=-1',
        'allow-nether=false',
        'enable-command-block=false'
    )
    Set-Content -LiteralPath (Join-Path $universeDir 'server.properties') -Value $properties -Encoding ASCII
}

# ---- JVM: light startup + fail-fast on OOM ----
$jvm.Add('-Xmx' + $MaxHeapMb + 'm')
$jvm.Add('-Xms512m')
$jvm.Add('-XX:+UseSerialGC')
$jvm.Add('-XX:TieredStopAtLevel=1')
$jvm.Add('-Xshare:auto')
$jvm.Add('-XX:+ExitOnOutOfMemoryError')
$jvm.Add('-XX:MaxMetaspaceSize=1g')
$jvm.Add('-Dfml.queryResult=confirm')
$jvm.Add('-Duniyaml.precompile=true')
$jvm.Add('-Dforge.logging.console.level=info')

# ---- game arguments: server target, no GUI, isolated world ----
$game = New-Object System.Collections.Generic.List[string]
$launchTargetSeen = $false
if ($data.arguments -and $data.arguments.game) {
    $skipNext = $false
    foreach ($arg in $data.arguments.game) {
        $text = [string]$arg
        if ($skipNext) { $skipNext = $false; continue }
        if ($text -eq '--launchTarget') {
            $game.Add('--launchTarget')
            $game.Add('forgeserver')
            $launchTargetSeen = $true
            $skipNext = $true
            continue
        }
        if ($text -match '^\$\{') { continue }
        $expanded = Expand-Placeholders $text
        if ($expanded -match '\$\{') { continue }
        $game.Add($expanded)
    }
}
if (-not $launchTargetSeen) {
    $game.Add('--launchTarget')
    $game.Add('forgeserver')
}
$game.Add('--nogui')
$game.Add('--gameDir')
$game.Add($instanceDir)
$game.Add('--universe')
$game.Add($universeDir)
$game.Add('--world')
$game.Add('precompile')

$argfile = Join-Path $instanceDir 'uniyaml-run.args'
$lines = New-Object System.Collections.Generic.List[string]
$lines.Add('-cp')
$lines.Add($classpathText)
foreach ($arg in $jvm) { $lines.Add($arg) }
$lines.Add($mainClass)
foreach ($arg in $game) { $lines.Add($arg) }

# Quote only what needs quoting; Java's argfile understands quoted values.
$escaped = $lines | ForEach-Object {
    if ($_ -match '[\s"]') { '"' + $_.Replace('\', '\\').Replace('"', '\"') + '"' } else { $_ }
}
Set-Content -LiteralPath $argfile -Value $escaped -Encoding ASCII

$javaExe = $Java
if ($javaExe -eq '') {
    if ($env:JAVA_HOME) { $javaExe = Join-Path $env:JAVA_HOME 'bin\java.exe' } else { $javaExe = 'java' }
}

Write-Host "precompile: profile   $($profile.FullName)"
Write-Host "precompile: classpath $($classpath.Count) jars"
Write-Host "precompile: heap      ${MaxHeapMb}m (ExitOnOutOfMemoryError, SerialGC, C1 only)"
Write-Host "precompile: world     $universeDir (deleted afterwards unless -KeepWorld)"
Write-Host "precompile: argfile   $argfile"
Write-Host "precompile: java      $javaExe"
Write-Host "precompile: target    forgeserver (no client, no assets, --nogui)"
Write-Host "precompile: logs stream to this console; full log stays in $instanceDir\logs\latest.log"

if ($DryRun) {
    Write-Host ''
    Write-Host '--- argfile ---'
    Get-Content $argfile | ForEach-Object { if ($_.Length -gt 300) { $_.Substring(0, 300) + ' ...' } else { $_ } }
    Write-Host '--- dry run, nothing executed ---'
    exit 0
}

$started = Get-Date
# The game writes to stderr on failures; with $ErrorActionPreference='Stop' that would abort
# the script *before* cleanup. Run it with stderr as data, then restore the preference.
$previousPreference = $ErrorActionPreference
$ErrorActionPreference = 'Continue'
# run from the throwaway universe dir so server.properties (flat world, no structures) is the one used
Push-Location -LiteralPath $universeDir
try {
    & $javaExe "@$argfile"
    $code = $LASTEXITCODE
} finally {
    Pop-Location
    $ErrorActionPreference = $previousPreference
}
if ($null -eq $code) { $code = 1 }
$elapsed = [int]((Get-Date) - $started).TotalSeconds

# ---- cleanup: never leave a save or a world behind ----
if (-not $KeepWorld) {
    if (Test-Path -LiteralPath $universeDir) {
        Remove-Item -LiteralPath $universeDir -Recurse -Force -ErrorAction SilentlyContinue
    }
}
if ($createdEula -and (Test-Path -LiteralPath $eulaPath)) {
    Remove-Item -LiteralPath $eulaPath -Force -ErrorAction SilentlyContinue
}

Write-Host ''
Write-Host "precompile: game exited with $code (0 = accepted, 2 = rejected) after ${elapsed}s"
Write-Host "precompile: report $instanceDir\config\uniyaml\last-run.json"
exit $code
