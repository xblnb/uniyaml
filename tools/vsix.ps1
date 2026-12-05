# Build a minimal VSIX for the local UniYAML extension and install it.
# ASCII-only on purpose: Windows PowerShell reads BOM-less scripts as ANSI.
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$src = Join-Path $root 'vscode'
$pkg = Get-Content (Join-Path $src 'package.json') -Raw -Encoding UTF8 | ConvertFrom-Json
$out = Join-Path $root "x-lint\uniyaml-$($pkg.version).vsix"
if (Test-Path $out) { Remove-Item $out -Force }

Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem

$work = Join-Path $root 'x-lint\vsix-stage'
if (Test-Path $work) { Remove-Item $work -Recurse -Force }
New-Item -ItemType Directory -Force (Join-Path $work 'extension') | Out-Null
Copy-Item (Join-Path $src '*') (Join-Path $work 'extension') -Recurse -Force
Copy-Item (Join-Path $root 'LICENSE') (Join-Path $work 'extension\LICENSE.txt') -Force

$manifest = @"
<?xml version="1.0" encoding="utf-8"?>
<PackageManifest Version="2.0.0" xmlns="http://schemas.microsoft.com/developer/vsx-schema/2011" xmlns:d="http://schemas.microsoft.com/developer/vsx-schema-design/2011">
  <Metadata>
    <Identity Language="en-US" Id="$($pkg.name)" Version="$($pkg.version)" Publisher="$($pkg.publisher)" />
    <DisplayName>$($pkg.displayName)</DisplayName>
    <Description xml:space="preserve">$($pkg.description)</Description>
    <Tags>minecraft,yaml,datapack,lsp</Tags>
    <Categories>Programming Languages,Linters</Categories>
    <GalleryFlags>Public</GalleryFlags>
    <Properties>
      <Property Id="Microsoft.VisualStudio.Code.Engine" Value="$($pkg.engines.vscode)" />
      <Property Id="Microsoft.VisualStudio.Code.ExtensionKind" Value="workspace" />
      <Property Id="Microsoft.VisualStudio.Services.Links.Source" Value="https://github.com/xblnb/uniyaml" />
    </Properties>
  </Metadata>
  <Installation>
    <InstallationTarget Id="Microsoft.VisualStudio.Code" />
  </Installation>
  <Dependencies />
  <Assets>
    <Asset Type="Microsoft.VisualStudio.Code.Manifest" Path="extension/package.json" Addressable="true" />
  </Assets>
</PackageManifest>
"@
[IO.File]::WriteAllText((Join-Path $work 'extension.vsixmanifest'), $manifest, (New-Object System.Text.UTF8Encoding($false)))

$contentTypes = @"
<?xml version="1.0" encoding="utf-8"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension=".json" ContentType="application/json" />
  <Default Extension=".js" ContentType="application/javascript" />
  <Default Extension=".png" ContentType="image/png" />
  <Default Extension=".md" ContentType="text/markdown" />
  <Default Extension=".txt" ContentType="text/plain" />
  <Default Extension=".vsixmanifest" ContentType="text/xml" />
</Types>
"@
[IO.File]::WriteAllText((Join-Path $work '[Content_Types].xml'), $contentTypes, (New-Object System.Text.UTF8Encoding($false)))

if (Test-Path $out) { Remove-Item $out -Force }
[IO.Compression.ZipFile]::CreateFromDirectory($work, $out)
Write-Host "vsix: $out ($([math]::Round((Get-Item $out).Length / 1KB)) KB)"

$codeCmd = Join-Path $env:LOCALAPPDATA 'Programs\Microsoft VS Code\bin\code.cmd'
if (-not (Test-Path $codeCmd)) { throw 'code.cmd not found' }
$previous = $ErrorActionPreference
$ErrorActionPreference = 'Continue'
& $codeCmd --install-extension $out --force 2>&1 | Where-Object { $_ -notmatch 'DeprecationWarning|url.parse' } | ForEach-Object { $_ }
$ErrorActionPreference = $previous
Write-Host 'installed'
