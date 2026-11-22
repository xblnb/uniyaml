$ErrorActionPreference = 'Stop'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
$root = Split-Path -Parent $PSScriptRoot`n$dir = Join-Path $root "runs\server\mods"
New-Item -ItemType Directory $dir -Force | Out-Null
$headers = @{ 'User-Agent' = 'UniYAML-modpack-test/0.1 (local test)' }
$loaders = [uri]::EscapeDataString('["neoforge"]')
$game = [uri]::EscapeDataString('["1.21.1"]')
$seen = @{}

function Get-Version($projectId) {
    $url = "https://api.modrinth.com/v2/project/$projectId/version?loaders=$loaders&game_versions=$game"
    $versions = Invoke-RestMethod -Uri $url -Headers $headers -TimeoutSec 30
    if (-not $versions -or $versions.Count -eq 0) { return $null }
    return $versions[0]
}

function Add-Mod($projectId, $label) {
    if ($seen.ContainsKey($projectId)) { return }
    $seen[$projectId] = $true
    $version = Get-Version $projectId
    if (-not $version) {
        Write-Output "skip $label (no 1.21.1 neoforge version)"
        return
    }
    foreach ($file in $version.files) {
        if ($file.primary -eq $true -or $version.files.Count -eq 1) {
            $target = Join-Path $dir $file.filename
            if (-not (Test-Path $target)) {
                Invoke-WebRequest -Uri $file.url -OutFile $target -Headers $headers -TimeoutSec 180
                Write-Output "downloaded $($file.filename)"
            } else {
                Write-Output "exists $($file.filename)"
            }
            break
        }
    }
    foreach ($dep in $version.dependencies) {
        if ($dep.dependency_type -eq 'required' -and $dep.project_id) {
            Add-Mod ([string]$dep.project_id) ("dep of " + $label)
        }
    }
}

foreach ($id in @('SzzJttH8', '8T53F0sy', 'u6dRKJwZ', '1bokaNcj', 'NcUtCpym')) {
    Add-Mod $id $id
}

$ftb = @(
    @('ftb-quests-neoforge', '2101.1.39'),
    @('ftb-library-neoforge', '2101.1.40'),
    @('ftb-teams-neoforge', '2101.1.12')
)
foreach ($item in $ftb) {
    $name = $item[0]
    $version = $item[1]
    $file = "$name-$version.jar"
    $target = Join-Path $dir $file
    if (-not (Test-Path $target)) {
        $url = "https://maven.ftb.dev/releases/dev/ftb/mods/$name/$version/$file"
        Invoke-WebRequest -Uri $url -OutFile $target -Headers $headers -TimeoutSec 180
        Write-Output "downloaded $file"
    } else {
        Write-Output "exists $file"
    }
}

Write-Output ("mods now: " + (Get-ChildItem $dir -Filter *.jar).Count)
