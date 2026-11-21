# Cross-loader consistency regression.
#   .\tools\regression.ps1
# 1) offline manifest determinism (same scripts -> same hash twice)
# 2) if both runtime manifests exist AND both runs used the same scripts,
#    compare them byte for byte
# ASCII-only on purpose: Windows PowerShell reads BOM-less scripts as ANSI.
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

# Digest the script set a run was generated from: comparing manifests produced from
# different scripts only proves the scripts differ, not that the loaders disagree.
function Get-ScriptSetDigest {
    param([string]$Dir)
    if (-not (Test-Path $Dir)) {
        return $null
    }
    $lines = Get-ChildItem $Dir -Recurse -File -Include *.yaml, *.yml |
        Sort-Object FullName |
        ForEach-Object {
            $relative = $_.FullName.Substring((Resolve-Path $Dir).Path.Length)
            $relative + '=' + (Get-FileHash $_.FullName -Algorithm SHA256).Hash
        }
    $text = [string]::Join("`n", $lines)
    $sha = [System.Security.Cryptography.SHA256]::Create()
    $bytes = $sha.ComputeHash([Text.Encoding]::UTF8.GetBytes($text))
    return ([BitConverter]::ToString($bytes) -replace '-', '')
}

$hash1 = Get-ManifestHash
$hash2 = Get-ManifestHash
$deterministic = $hash1 -eq $hash2

Write-Host ("offline manifest hash : {0}" -f $hash1)
Write-Host ("offline determinism   : {0}" -f $(if ($deterministic) { 'OK' } else { 'FAILED' }))

if (-not $deterministic) { exit 1 }

$neoforgeManifest = Join-Path $root 'runs\server\config\uniyaml\manifest.json'
$fabricManifest = Join-Path $root 'fabric\run\config\uniyaml\manifest.json'

if (-not ((Test-Path $neoforgeManifest) -and (Test-Path $fabricManifest))) {
    Write-Host 'runtime manifests not found; run both dev servers first:'
    Write-Host '  .\gradlew.bat runServer'
    Write-Host '  .\gradlew.bat -p fabric runServer'
    exit 0
}

$neoforgeScripts = Get-ScriptSetDigest (Join-Path $root 'runs\server\config\uniyaml\scripts')
$fabricScripts = Get-ScriptSetDigest (Join-Path $root 'fabric\run\config\uniyaml\scripts')

if ($neoforgeScripts -ne $fabricScripts) {
    Write-Host 'cross-loader identity : SKIPPED (the two runs used different script sets)'
    Write-Host ("  neoforge scripts {0}" -f $neoforgeScripts)
    Write-Host ("  fabric   scripts {0}" -f $fabricScripts)
    Write-Host '  copy the same scripts into both instances and re-run both servers.'
    exit 0
}

$a = Get-FileHash $neoforgeManifest -Algorithm SHA256
$b = Get-FileHash $fabricManifest -Algorithm SHA256
Write-Host ("neoforge manifest    : {0}" -f $a.Hash)
Write-Host ("fabric manifest      : {0}" -f $b.Hash)
$same = $a.Hash -eq $b.Hash
Write-Host ("cross-loader identity : {0}" -f $(if ($same) { 'OK' } else { 'FAILED' }))
if (-not $same) { exit 1 }

exit 0
