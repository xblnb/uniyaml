# Build the two release jars (NeoForge 1.21.1, Fabric 1.21.1) and lay them out
# in release/ together with the license files. Nothing here is committed:
# release/ is gitignored; GitHub releases host the jars.
#
#   .\tools\release.ps1              # build + package
#   .\tools\release.ps1 -SkipBuild   # package existing jars
#
# ASCII-only on purpose: Windows PowerShell reads BOM-less scripts as ANSI.

param(
    [string]$Version = '',
    [string]$McVersion = '1.21.1',
    [switch]$SkipBuild
)
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot

if (-not $Version) {
    $Version = (
        Select-String -Path (Join-Path $root 'gradle.properties') -Pattern '^mod_version='
    ).Line -replace '^mod_version=', ''
}

if (-not $SkipBuild) {
    Write-Host 'release: building NeoForge jar'
    pushd $root
    & .\gradlew.bat build --console=plain
    if ($LASTEXITCODE -ne 0) { throw 'NeoForge build failed' }
    popd

    $env:UNIYAML_MC = $McVersion
    Write-Host "release: building Forge $McVersion jar"
    pushd $root
    & .\gradlew.bat -p forge build --console=plain
    if ($LASTEXITCODE -ne 0) { throw 'Forge build failed' }
    popd

    Write-Host "release: building Fabric $McVersion jar"
    pushd $root
    & .\gradlew.bat -p fabric build --console=plain
    if ($LASTEXITCODE -ne 0) { throw 'Fabric build failed' }
    popd
    Remove-Item Env:UNIYAML_MC -ErrorAction SilentlyContinue
}

$neoJar = Join-Path $root "build\libs\uniyaml-$Version.jar"
$fabricJar = Join-Path $root "fabric\build\libs\uniyaml-fabric-$McVersion-$Version.jar"
$forgeJar = Join-Path $root "forge\build\libs\uniyaml-forge-$McVersion-$Version.jar"
foreach ($jar in @($neoJar, $fabricJar, $forgeJar)) {
    if (-not (Test-Path $jar)) {
        throw "missing jar: $jar (run without -SkipBuild)"
    }
}

$out = Join-Path $root "release\uniyaml-$Version-mc$McVersion"
New-Item -ItemType Directory -Force $out | Out-Null
Copy-Item $neoJar (Join-Path $out "uniyaml-neoforge-$McVersion-$Version.jar") -Force
Copy-Item $fabricJar (Join-Path $out "uniyaml-fabric-$McVersion-$Version.jar") -Force
Copy-Item $forgeJar (Join-Path $out "uniyaml-forge-$McVersion-$Version.jar") -Force
foreach ($file in @('LICENSE', 'THIRD_PARTY_NOTICES.md')) {
    Copy-Item (Join-Path $root $file) (Join-Path $out $file) -Force
}
if (Test-Path (Join-Path $root 'README.md')) {
    Copy-Item (Join-Path $root 'README.md') (Join-Path $out 'README.md') -Force
}

Get-ChildItem $out -Filter *.jar | ForEach-Object {
    $hash = (Get-FileHash $_.FullName -Algorithm SHA256).Hash.ToLower()
    "{0}  {1:N0} KB  sha256 {2}" -f $_.Name, ($_.Length / 1KB), $hash
}
Get-ChildItem $out -Filter *.jar | ForEach-Object {
    $hash = (Get-FileHash $_.FullName -Algorithm SHA256).Hash.ToLower()
    "$hash  $($_.Name)" | Add-Content -Encoding ASCII (Join-Path $out 'SHA256SUMS')
}
Write-Host "release: $out"
