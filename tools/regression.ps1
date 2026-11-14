# Cross-loader consistency regression.
#   .\tools\regression.ps1
# 1) offline manifest determinism (same scripts -> same hash twice)
# 2) if both runtime manifests exist, compare them byte for byte
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$lint = Join-Path $PSScriptRoot 'lint.ps1'
$scripts = Join-Path $root 'examples\scripts'

function Get-ManifestHash {
    param([string[]]$Extra)
    $output = & $lint --manifest $scripts @Extra 2>&1 | Out-String
    $match = [regex]::Match($output, '"hash": "([0-9a-f]+)"')
    if (-not $match.Success) {
        throw "manifest hash not found in lint output"
    }
    return $match.Groups[1].Value
}

$hash1 = Get-ManifestHash
$hash2 = Get-ManifestHash
$deterministic = $hash1 -eq $hash2

Write-Host ("offline manifest hash : {0}" -f $hash1)
Write-Host ("offline determinism   : {0}" -f $(if ($deterministic) { 'OK' } else { 'FAILED' }))

if (-not $deterministic) { exit 1 }

$neoforgeManifest = Join-Path $root 'runs\server\config\uniyaml\manifest.json'
$fabricManifest = Join-Path $root 'fabric\run\config\uniyaml\manifest.json'

if ((Test-Path $neoforgeManifest) -and (Test-Path $fabricManifest)) {
    $a = Get-FileHash $neoforgeManifest -Algorithm SHA256
    $b = Get-FileHash $fabricManifest -Algorithm SHA256
    Write-Host ("neoforge manifest    : {0}" -f $a.Hash)
    Write-Host ("fabric manifest      : {0}" -f $b.Hash)
    $same = $a.Hash -eq $b.Hash
    Write-Host ("cross-loader identity : {0}" -f $(if ($same) { 'OK' } else { 'FAILED' }))
    if (-not $same) { exit 1 }
} else {
    Write-Host 'runtime manifests not found; run both dev servers first:'
    Write-Host '  .\gradlew.bat runServer'
    Write-Host '  .\gradlew.bat -p fabric runServer'
}

exit 0
