# Upload the three loader jars to CurseForge.
#
#   $env:CURSEFORGE_TOKEN = '...'          # project API token
#   $env:CURSEFORGE_PROJECT_ID = '123456'
#   .\tools\curseforge.ps1 -DryRun
#   .\tools\curseforge.ps1
#
# Any argument can come from the environment instead:
#   CURSEFORGE_TOKEN, CURSEFORGE_PROJECT_ID, CURSEFORGE_RELEASE_DIR,
#   CURSEFORGE_RELEASE_TYPE, CURSEFORGE_GAME_VERSION
#
# ASCII-only on purpose: Windows PowerShell reads BOM-less scripts as ANSI.

param(
    [string]$ProjectId = $env:CURSEFORGE_PROJECT_ID,
    [string]$Token = $env:CURSEFORGE_TOKEN,
    [string]$GameVersion = $(if ($env:CURSEFORGE_GAME_VERSION) { $env:CURSEFORGE_GAME_VERSION } else { '1.21.1' }),
    [string]$ReleaseType = $(if ($env:CURSEFORGE_RELEASE_TYPE) { $env:CURSEFORGE_RELEASE_TYPE } else { 'beta' }),
    [string]$ReleaseDir = $env:CURSEFORGE_RELEASE_DIR,
    [string]$Changelog,
    [switch]$DryRun
)
$ErrorActionPreference = 'Stop'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$root = Split-Path -Parent $PSScriptRoot
if (-not $ReleaseDir) {
    $version = (
        Select-String -Path (Join-Path $root 'gradle.properties') -Pattern '^mod_version='
    ).Line -replace '^mod_version=', ''
    $ReleaseDir = Join-Path $root "release\uniyaml-$version-mc$GameVersion"
}
if (-not (Test-Path $ReleaseDir)) {
    throw "release directory not found: $ReleaseDir (run tools\release.ps1 first)"
}
if (-not $Changelog) {
    $changelogFile = Join-Path $ReleaseDir 'CHANGELOG.md'
    if (Test-Path $changelogFile) {
        $Changelog = Get-Content $changelogFile -Raw
    } else {
        $Changelog = 'See the GitHub release notes.'
    }
}

function LoaderOf([string]$name) {
    if ($name -match 'neoforge') { return 'NeoForge' }
    if ($name -match 'fabric') { return 'Fabric' }
    return 'Forge'
}

$jars = Get-ChildItem $ReleaseDir -Filter *.jar
if (-not $jars) {
    throw "no jars in $ReleaseDir"
}

foreach ($jar in $jars) {
    $loader = LoaderOf $jar.Name
    $display = $jar.BaseName
    $changelogEncoded = [Uri]::EscapeDataString($Changelog)
    $displayEncoded = [Uri]::EscapeDataString($display)
    $query = "gameVersion=$GameVersion&gameVersion=$loader&releaseType=$ReleaseType" +
        "&changelogType=markdown&changelog=$changelogEncoded&displayName=$displayEncoded"
    $url = "https://minecraft.curseforge.com/api/projects/$ProjectId/upload?$query"
    if ($DryRun) {
        Write-Host ("dry-run: {0} ({1}) -> {2}" -f $jar.Name, $loader, $url)
        continue
    }
    if (-not $Token) { throw 'CURSEFORGE_TOKEN is not set' }
    try {
        $response = Invoke-RestMethod -Method Post -Uri $url `
            -Headers @{ 'X-Api-Token' = $Token } `
            -Form @{ file = $jar } `
            -TimeoutSec 300
        Write-Host ("uploaded: {0} -> file id {1}" -f $jar.Name, $response.id)
    } catch {
        Write-Host ("failed: {0}: {1}" -f $jar.Name, $_.Exception.Message)
        throw
    }
}
Write-Host "curseforge: done ($($jars.Count) jars, $ReleaseType, $GameVersion)"
