param(
    [string]$Dir = "runs/server/mods",
    [int]$Limit = 50
)
$ErrorActionPreference = 'Stop'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
New-Item -ItemType Directory $Dir -Force | Out-Null

$slugs = @(
    'create', 'createaddition', 'createcafe', 'create-confectionery', 'create-enchantment-industry',
    'mekanism', 'mekanism-generators', 'mekanism-tools', 'powah', 'ae2',
    'applied-mekanistics', 'immersiveengineering', 'thermal-expansion', 'thermal-foundation',
    'thermal-dynamics', 'pipez', 'laserio', 'modular-routers', 'refined-storage', 'storage-drawers',
    'ars-nouveau', 'botania', 'occultism', 'malum', 'irons-spells-n-spellbooks', 'apotheosis',
    'goety', 'eidolon-repraised', 'roots-classic',
    'farmers-delight', 'nethers-delight', 'ends-delight', 'delightful', 'cultural-delights',
    'croptopia', 'farmers-respite',
    'alexs-mobs', 'alexs-caves', 'mowzies-mobs', 'cataclysm', 'aquamirae', 'born-in-chaos',
    'epic-fight', 'simply-swords',
    'macaws-bridges', 'macaws-doors', 'macaws-fences-and-walls', 'macaws-lights-and-lamps',
    'macaws-paths-and-pavings', 'macaws-roofs', 'macaws-trapdoors', 'macaws-windows',
    'supplementaries', 'handcrafted', 'chipped', 'framedblocks', 'another-furniture',
    'fantasy-furniture', 'beautify',
    'waystones', 'ftb-quests', 'ftb-library', 'ftb-teams', 'jei', 'jade', 'curios', 'geckolib',
    'patchouli', 'architectury-api', 'cloth-config', 'balm', 'bookshelf-lib', 'citadel',
    'smartbrainlib', 'moonlight', 'placebo', 'resourceful-lib', 'modernfix', 'ferritecore',
    'entityculling', 'spark', 'configured', 'catalogue', 'toast-control', 'better-advancements',
    'default-options', 'ftb-essentials'
)

$headers = @{ 'User-Agent' = 'UniYAML-modpack-test/0.1 (local test)' }
$encodedLoaders = [uri]::EscapeDataString('["neoforge"]')
$encodedGame = [uri]::EscapeDataString('["1.21.1"]')
$seenProjects = @{}
$downloaded = New-Object System.Collections.ArrayList
$skipped = New-Object System.Collections.ArrayList

function Get-Version($projectId) {
    $url = "https://api.modrinth.com/v2/project/$projectId/version?loaders=$encodedLoaders&game_versions=$encodedGame"
    try {
        $versions = Invoke-RestMethod -Uri $url -Headers $headers -TimeoutSec 30
    } catch {
        return $null
    }
    if (-not $versions -or $versions.Count -eq 0) {
        return $null
    }
    return $versions[0]
}

function Add-Project($projectId, $slug) {
    if ($seenProjects.ContainsKey($projectId)) {
        return
    }
    if ($downloaded.Count -ge $Limit) {
        return
    }
    $version = Get-Version $projectId
    if (-not $version) {
        [void]$skipped.Add($slug)
        return
    }
    $seenProjects[$projectId] = $true
    foreach ($file in $version.files) {
        if ($file.primary -eq $true -or $version.files.Count -eq 1) {
            $target = Join-Path $Dir $file.filename
            if (-not (Test-Path $target)) {
                try {
                    Invoke-WebRequest -Uri $file.url -OutFile $target -Headers $headers -TimeoutSec 120
                    Write-Output ("downloaded {0} <- {1}" -f $file.filename, $slug)
                    [void]$downloaded.Add($slug)
                } catch {
                    Write-Output ("failed {0}: {1}" -f $slug, $_.Exception.Message)
                }
            } else {
                [void]$downloaded.Add($slug)
            }
            break
        }
    }
    foreach ($dep in $version.dependencies) {
        if ($dep.dependency_type -eq 'required' -and $dep.project_id) {
            if (-not $seenProjects.ContainsKey([string]$dep.project_id)) {
                Add-Project ([string]$dep.project_id) ("dep:" + $dep.project_id)
            }
        }
    }
}

foreach ($slug in $slugs) {
    if ($downloaded.Count -ge $Limit) {
        break
    }
    try {
        $project = Invoke-RestMethod -Uri "https://api.modrinth.com/v2/project/$slug" -Headers $headers -TimeoutSec 30
    } catch {
        Write-Output ("skip {0} (not on Modrinth)" -f $slug)
        [void]$skipped.Add($slug)
        continue
    }
    Add-Project ([string]$project.id) $slug
}

Write-Output ("done: {0} mods (with deps), skipped {1}" -f $downloaded.Count, $skipped.Count)
Write-Output ("skipped: " + ($skipped -join ', '))
