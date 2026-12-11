# Real compile check (no Minecraft launch): javac against the same jars the build uses.
#
# Preferred classpath: build\typecheck-classpath.txt, written by
#   .\gradlew.bat typecheckClasspath
# which is exactly what Gradle compiles the mod with, so it works on any machine.
# Without that file the script falls back to the NeoFormRuntime cache (merged
# Minecraft+NeoForge jar) plus the library jars of ~/.gradle/caches/modules-2, which is
# how a local checkout usually has it. A CI runner has no neoformruntime cache at all,
# so CI writes the file first.
#
# Usage: .\tools\typecheck.ps1 (Gradle not required when the cache layout is present)
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$gradleModules = Join-Path $env:USERPROFILE '.gradle\caches\modules-2\files-2.1'
$nfrt = Join-Path $env:USERPROFILE '.gradle\caches\neoformruntime'

# A failing step in CI is only visible through the check-run annotations, so every
# failure mode below prints an ::error:: line that carries the diagnosis.
function Fail([string]$message) {
    Write-Host "::error::typecheck: $message"
    Write-Host $message
    exit 1
}

$classpathFile = Join-Path $root 'build\typecheck-classpath.txt'
$classpath = $null
if (Test-Path $classpathFile) {
    $raw = Get-Content $classpathFile -Raw
    if ($raw) {
        $raw = $raw.Trim().TrimEnd(';')
        if ($raw) {
            $classpath = $raw
            Write-Host "typecheck: using the compile classpath Gradle wrote to $classpathFile"
        }
    }
}

if (-not $classpath) {
    $mergedCandidates = @()
    if (Test-Path $nfrt) {
        $mergedCandidates += Get-ChildItem $nfrt -Recurse -File -ErrorAction SilentlyContinue |
            Where-Object { $_.Name -like '*WithNeoForge*_output.jar' } |
            Sort-Object LastWriteTime -Descending
    }
    $merged = $mergedCandidates | Select-Object -First 1
    if (-not $merged) {
        Fail ("no classpath: $classpathFile is missing and the merged Minecraft+NeoForge jar was not " +
            "found under $nfrt (recursive, '*WithNeoForge*_output.jar'). " +
            "Run '.\gradlew.bat typecheckClasspath' once, or a full build.")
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
    if (-not $snakeyaml) {
        # Same jar the build resolves, so a clean machine does not need the network here.
        $snakeyaml = Get-ChildItem (Join-Path $gradleModules 'org.yaml') -Recurse -File -Filter 'snakeyaml-*.jar' `
            -ErrorAction SilentlyContinue | Select-Object -First 1
    }
    if ($snakeyaml) {
        $target = Join-Path $libs $snakeyaml.Name
        if (-not (Test-Path $target)) { Copy-Item $snakeyaml.FullName $libs -Force }
    }
    $snakeyamlLocal = Get-ChildItem $libs -Filter 'snakeyaml-*.jar' -ErrorAction SilentlyContinue
    if (-not $snakeyamlLocal) {
        try {
            Invoke-WebRequest -Uri 'https://repo1.maven.org/maven2/org/yaml/snakeyaml/2.2/snakeyaml-2.2.jar' `
                -OutFile (Join-Path $libs 'snakeyaml-2.2.jar')
        } catch {
            Fail "snakeyaml is neither in .tools nor in the Gradle cache, and the download failed: $($_.Exception.Message)"
        }
    }
    $classpath = "$libs\*;$($merged.FullName)"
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
# $ErrorActionPreference is Stop: a native command that writes a warning to stderr would
# become a terminating NativeCommandError and hide javac's real exit code.
$previousErrorAction = $ErrorActionPreference
$ErrorActionPreference = 'Continue'
try {
    # -implicit:none + empty -sourcepath: the merged jar also contains .java sources,
    # which javac would otherwise try to compile.
    $javacOutput = & $javac -encoding UTF-8 -proc:none -implicit:none -sourcepath $empty `
        -d $out -cp $classpath $sources 2>&1 | Out-String
    $exit = $LASTEXITCODE
    $ErrorActionPreference = $previousErrorAction
    if ($exit -eq 0) {
        Write-Host "typecheck OK ($($sources.Count) files)"
    } else {
        Write-Host $javacOutput
        # Keep the first errors visible in the check-run annotation, without the job log.
        $errors = ($javacOutput -split "`r?`n") |
            Where-Object { $_ -match '\.java:\d+|error:' } |
            Select-Object -First 6
        foreach ($line in $errors) { Write-Host "::error::javac: $($line.Trim())" }
        if (-not $errors) { Write-Host "::error::typecheck: javac failed with exit $exit" }
    }
    exit $exit
}
finally {
    [Console]::OutputEncoding = $previousEncoding
}
