# Lightweight "real run" launcher for UniYAML.
#
#   .\tools\run-real.ps1 -Instance "D:\instances\my-pack"
#   .\tools\run-real.ps1 -Instance "..." -DryRun      # print/write the argfile, run nothing
#
# What it does: read the NeoForge profile the player already installed
# (versions/neoforge-*/neoforge-*.json), assemble its libraries into a classpath,
# write a Java @argfile, and start the *server* launch target with our validation
# switch. No client, no window, no assets, no world UI - the game logs go straight
# to this console (stdio is inherited, nothing is captured or rewritten).
#
# Why an argfile: the classpath of a modded instance is far longer than the
# Windows command line limit.
#
# ASCII-only on purpose: Windows PowerShell reads BOM-less scripts as ANSI.

param(
    [Parameter(Mandatory = $true)][string]$Instance,
    [string]$Version = '',
    [string]$Java = '',
    [int]$MaxHeapMb = 2048,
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
$natives = New-Object System.Collections.Generic.List[string]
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
    $native = $null
    if ($library.downloads -and $library.downloads.classifiers) {
        $native = $library.downloads.classifiers.'natives-windows'
    }
    if ($native -and $native.path) {
        $nativeDir = Join-Path $instanceDir ('uniyaml-natives\' + [IO.Path]::GetFileNameWithoutExtension($native.path))
        $natives.Add($nativeDir)
    }
}

if ($classpath.Count -eq 0) {
    Fail "no libraries resolved from $($profile.FullName); run the vanilla launcher once so it downloads them"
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
# Our own: light startup + the validation switch. No assets, no client.
$jvm.Add('-Xmx' + $MaxHeapMb + 'm')
$jvm.Add('-XX:+UseSerialGC')
$jvm.Add('-XX:TieredStopAtLevel=1')
$jvm.Add('-Xshare:auto')
$jvm.Add('-Dfml.queryResult=confirm')
$jvm.Add('-Duniyaml.precompile=true')
$jvm.Add('-Dforge.logging.console.level=info')

# Game arguments: take the profile's, flip the launch target to the server,
# and force --nogui + the instance game dir.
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

& $javaExe "@$argfile"
$code = $LASTEXITCODE
Write-Host ''
Write-Host "precompile: game exited with $code (0 = accepted, 2 = rejected, see $instanceDir\config\uniyaml\last-run.json)"
exit $code
