# Editor latency budget: didOpen/didChange -> diagnostics must stay under 100 ms (p95).
#   .\tools\latency.ps1 [root]        default root: runs\server (has registry/recipes snapshots)
# Requires build\libs\uniyaml-<version>.jar (run gradlew build first).
# ASCII-only on purpose: Windows PowerShell reads BOM-less scripts as ANSI.
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$version = (
    Select-String -Path (Join-Path $root 'gradle.properties') -Pattern '^mod_version='
).Line -replace '^mod_version=', ''
$jar = Join-Path $root "build\libs\uniyaml-$version.jar"
if (-not (Test-Path $jar)) {
    Write-Output "jar not found: $jar (run .\gradlew.bat build first)"
    exit 1
}
$instance = if ($args.Count -ge 1) { $args[0] } else { Join-Path $root 'runs\server' }

$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\java.exe' } else { 'java' }
$javac = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\javac.exe' } else { 'javac' }
$out = Join-Path $root 'x-lint\tools'
New-Item -ItemType Directory -Force $out | Out-Null

& $javac -encoding UTF-8 -d $out (Join-Path $root 'tools\LspLatency.java')
if ($LASTEXITCODE -ne 0) {
    exit $LASTEXITCODE
}

& $java '-Dfile.encoding=UTF-8' -cp "$out;$jar" LspLatency $instance
exit $LASTEXITCODE
