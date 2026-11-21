# Real compile check (no Minecraft launch, no Gradle).
#
# Uses the NeoFormRuntime cache: the merged Minecraft + NeoForge jar plus the
# library jars cached under ~/.gradle/caches/modules-2. Sources are compiled
# with javac directly, so type errors in MC-facing code surface here.
#
# Usage: .\tools\typecheck.ps1 [-Quiet]
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$gradleModules = Join-Path $env:USERPROFILE '.gradle\caches\modules-2\files-2.1'
$nfrt = Join-Path $env:USERPROFILE '.gradle\caches\neoformruntime'
$merged = Get-ChildItem (Join-Path $nfrt 'intermediate_results') -Filter 'sourcesAndCompiledWithNeoForge_*_output.jar' |
    Select-Object -First 1

if (-not $merged) {
    throw 'Merged Minecraft+NeoForge jar not found in the NeoFormRuntime cache. Run a Gradle build once first.'
}

$libs = Join-Path $root 'x-lint\libs'
New-Item -ItemType Directory $libs -Force | Out-Null
# Top up missing jars on every run instead of "skip when the dir is non-empty":
# a stale dir made javac fail with "class file for ... not found" after a new
# dependency showed up (maven-artifact, needed by IModInfo#getVersion).
$groups = @(
    'com.mojang', 'org.slf4j', 'com.google.code.gson', 'com.google.guava',
    'io.netty', 'org.joml', 'org.apache.commons', 'org.apache.logging.log4j',
    'org.apache.maven',
    'it.unimi.dsi', 'net.neoforged', 'net.neoforged.fancymodloader',
    'net.neoforged.bus', 'net.neoforged.accesstransformers',
    'net.neoforged.installertools', 'net.neoforged.coremods'
)
foreach ($group in $groups) {
    $dir = Join-Path $gradleModules $group
    if (-not (Test-Path $dir)) { continue }
    Get-ChildItem $dir -Recurse -File -Filter *.jar |
        Where-Object { $_.Name -notmatch 'sources|javadoc' } |
        ForEach-Object {
            $target = Join-Path $libs $_.Name
            if (-not (Test-Path $target)) { Copy-Item $_.FullName $libs -Force }
        }
}
$snakeyaml = Get-ChildItem (Join-Path $root '.tools') -Filter 'snakeyaml-*.jar' -ErrorAction SilentlyContinue |
    Select-Object -First 1
if ($snakeyaml) {
    $target = Join-Path $libs $snakeyaml.Name
    if (-not (Test-Path $target)) { Copy-Item $snakeyaml.FullName $libs -Force }
}

$snakeyamlLocal = Get-ChildItem $libs -Filter 'snakeyaml-*.jar' -ErrorAction SilentlyContinue
if (-not $snakeyamlLocal) {
    Invoke-WebRequest -Uri 'https://repo1.maven.org/maven2/org/yaml/snakeyaml/2.2/snakeyaml-2.2.jar' `
        -OutFile (Join-Path $libs 'snakeyaml-2.2.jar')
}

$empty = Join-Path $root 'x-lint\empty'
New-Item -ItemType Directory $empty -Force | Out-Null
$out = Join-Path $root 'x-lint\real'
New-Item -ItemType Directory $out -Force | Out-Null

$sources = @()
$sources += Get-ChildItem (Join-Path $root 'src\main\java') -Recurse -Filter *.java |
    ForEach-Object { $_.FullName }
# 版本相关的类（1.21.1 版）；1.20.1 版由 fabric 构建验证
$sources += Get-ChildItem (Join-Path $root 'src\compat\v1211\java') -Recurse -Filter *.java |
    ForEach-Object { $_.FullName }
$javac = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\javac.exe' } else { 'javac' }

$previousEncoding = [Console]::OutputEncoding
[Console]::OutputEncoding = [Text.Encoding]::UTF8
try {
    # -implicit:none + empty -sourcepath: the merged jar also contains .java sources,
    # which javac would otherwise try to compile.
    & $javac -encoding UTF-8 -proc:none -implicit:none -sourcepath $empty `
        -d $out -cp "$libs\*;$($merged.FullName)" $sources
    if ($LASTEXITCODE -eq 0) {
        Write-Host "typecheck OK ($($sources.Count) files)"
    }
    exit $LASTEXITCODE
}
finally {
    [Console]::OutputEncoding = $previousEncoding
}
