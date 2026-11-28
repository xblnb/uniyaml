# Upload the three loader jars to Modrinth.
#
#   $env:MODRINTH_TOKEN = '...'        # token with VERSION_CREATE
#   .\tools\modrinth.ps1 -ProjectId uniyaml -DryRun
#   .\tools\modrinth.ps1 -ProjectId uniyaml
#
# Any argument can come from the environment instead:
#   MODRINTH_TOKEN, MODRINTH_PROJECT_ID, MODRINTH_VERSION, MODRINTH_CHANNEL,
#   MODRINTH_GAME_VERSION, MODRINTH_RELEASE_DIR
#
# ASCII-only on purpose: Windows PowerShell reads BOM-less scripts as ANSI.

param(
    [string]$ProjectId = $env:MODRINTH_PROJECT_ID,
    [string]$Version = $env:MODRINTH_VERSION,
    [string]$Channel = $(if ($env:MODRINTH_CHANNEL) { $env:MODRINTH_CHANNEL } else { 'release' }),
    [string]$GameVersion = $(if ($env:MODRINTH_GAME_VERSION) { $env:MODRINTH_GAME_VERSION } else { '1.21.1' }),
    [string]$ReleaseDir = $env:MODRINTH_RELEASE_DIR,
    [string]$Changelog,
    [switch]$PerLoaderSuffix,
    [switch]$DryRun
)
$ErrorActionPreference = 'Stop'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$root = Split-Path -Parent $PSScriptRoot
if (-not $Version) {
    $Version = (
        Select-String -Path (Join-Path $root 'gradle.properties') -Pattern '^mod_version='
    ).Line -replace '^mod_version=', ''
}
if (-not $ReleaseDir) {
    $ReleaseDir = Join-Path $root "release\uniyaml-$Version-mc$GameVersion"
}
if (-not $ProjectId) {
    throw 'ProjectId is required (or set MODRINTH_PROJECT_ID)'
}
if (-not $Changelog) {
    $Changelog = "UniYAML $Version for Minecraft $GameVersion."
}

$loaders = @(
    @{ Name = 'neoforge'; Pattern = 'uniyaml-neoforge-*.jar' },
    @{ Name = 'fabric';   Pattern = 'uniyaml-fabric-*.jar' },
    @{ Name = 'forge';    Pattern = 'uniyaml-forge-*.jar' }
)

$dependencies = @()
if ($env:MODRINTH_FABRIC_API_ID) {
    $dependencies += @{ project_id = $env:MODRINTH_FABRIC_API_ID; dependency_type = 'required' }
}

function New-VersionBody([string]$loader, [string]$fileName) {
    $body = [ordered]@{
        project_id     = $ProjectId
        name           = "UniYAML $Version ($loader)"
        version_number = $(if ($PerLoaderSuffix) { "$Version+$loader" } else { $Version })
        changelog      = $Changelog
        version_type   = $Channel
        loaders        = @($loader)
        game_versions  = @($GameVersion)
        environment    = 'client_and_server'
        status         = 'listed'
        featured       = $false
        dependencies   = $dependencies
        file_parts     = @('file')
        primary_file   = 'file'
    }
    if ($loader -eq 'fabric' -and -not $env:MODRINTH_FABRIC_API_ID) {
        # Fabric builds require Fabric API; the project id is stable on Modrinth.
        $body.dependencies = @(@{ project_id = 'P7dR8mSH'; dependency_type = 'required' })
    }
    return $body
}

function Send-Multipart([string]$uri, [string]$json, [string]$fileName, [byte[]]$bytes) {
    $boundary = [guid]::NewGuid().ToString('N')
    $memory = New-Object System.IO.MemoryStream
    $writer = New-Object System.IO.StreamWriter($memory, (New-Object System.Text.UTF8Encoding($false)))
    $writer.NewLine = "`r`n"
    $writer.Write("--$boundary`r`n")
    $writer.Write("Content-Disposition: form-data; name=`"data`"`r`n")
    $writer.Write("Content-Type: application/json`r`n`r`n")
    $writer.Write($json)
    $writer.Write("`r`n--$boundary`r`n")
    $writer.Write("Content-Disposition: form-data; name=`"file`"; filename=`"$fileName`"`r`n")
    $writer.Write("Content-Type: application/java-archive`r`n`r`n")
    $writer.Flush()
    $memory.Write($bytes, 0, $bytes.Length)
    $writer.Write("`r`n--$boundary--`r`n")
    $writer.Flush()
    $payload = $memory.ToArray()
    $writer.Dispose()
    $memory.Dispose()

    # Windows PowerShell 5.1 cannot post raw bytes with Invoke-RestMethod, so use HttpClient.
    Add-Type -AssemblyName System.Net.Http
    $client = New-Object System.Net.Http.HttpClient
    $client.DefaultRequestHeaders.Add('Authorization', $env:MODRINTH_TOKEN)
    $client.DefaultRequestHeaders.Add('User-Agent', 'uniyaml-release/0.1 (github.com/xblnb/uniyaml)')
    # PowerShell would expand the byte array into one argument per byte with New-Object.
    $content = [System.Net.Http.ByteArrayContent]::new($payload)
    $content.Headers.ContentType = [System.Net.Http.Headers.MediaTypeHeaderValue]::Parse("multipart/form-data; boundary=$boundary")
    $response = $client.PostAsync($uri, $content).GetAwaiter().GetResult()
    $text = $response.Content.ReadAsStringAsync().GetAwaiter().GetResult()
    $client.Dispose()
    return @{ Status = [int]$response.StatusCode; Body = $text }
}

$created = @()
foreach ($loader in $loaders) {
    $file = Get-ChildItem $ReleaseDir -Filter $loader.Pattern -File -ErrorAction SilentlyContinue |
        Sort-Object LastWriteTime -Descending | Select-Object -First 1
    if (-not $file) {
        Write-Host ("skip {0}: no jar matching {1} in {2}" -f $loader.Name, $loader.Pattern, $ReleaseDir)
        continue
    }
    $body = New-VersionBody $loader.Name $file.Name
    $json = $body | ConvertTo-Json -Depth 6 -Compress

    if ($DryRun) {
        Write-Host ("DRY RUN {0}: {1} ({2:N0} KB)" -f $loader.Name, $file.Name, ($file.Length / 1KB))
        Write-Host ("  data: {0}" -f $json)
        continue
    }
    if (-not $env:MODRINTH_TOKEN) {
        throw 'MODRINTH_TOKEN is required unless -DryRun is used'
    }

    $result = Send-Multipart 'https://api.modrinth.com/v2/version' $json $file.Name ([IO.File]::ReadAllBytes($file.FullName))
    if ($result.Status -eq 200) {
        $parsed = $result.Body | ConvertFrom-Json
        Write-Host ("created {0}: {1}" -f $loader.Name, $parsed.id)
        $created += $loader.Name
    } else {
        Write-Host ("FAILED {0} ({1}): {2}" -f $loader.Name, $result.Status, $result.Body)
        exit 1
    }
}

if ($DryRun) {
    Write-Host 'dry run complete; nothing was uploaded'
} else {
    Write-Host ("uploaded {0} version(s): {1}" -f $created.Count, ($created -join ', '))
}
