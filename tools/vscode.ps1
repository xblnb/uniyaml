# Install the UniYAML VS Code extension, or run it from source.
#   .\tools\vscode.ps1                      install into %USERPROFILE%\.vscode\extensions
#   .\tools\vscode.ps1 -ExtensionsDir D:\x  install into a custom extensions dir (testing)
#   .\tools\vscode.ps1 -Dev                 open a VS Code window with the extension loaded from source
# ASCII-only on purpose: Windows PowerShell reads BOM-less scripts as ANSI.
param(
    [switch]$Dev,
    [string]$ExtensionsDir = (Join-Path $env:USERPROFILE '.vscode\extensions')
)
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$source = Join-Path $root 'vscode'

if ($Dev) {
    & (Join-Path $PSScriptRoot 'lsp-build.ps1')

    $code = Get-Command code -ErrorAction SilentlyContinue
    if (-not $code) {
        $candidates = @(
            (Join-Path $env:LOCALAPPDATA 'Programs\Microsoft VS Code\Code.exe'),
            (Join-Path $env:ProgramFiles 'Microsoft VS Code\Code.exe')
        )
        $code = $candidates | Where-Object { Test-Path $_ } | Select-Object -First 1
    } else {
        $code = $code.Source
    }
    if (-not $code) {
        Write-Host 'VS Code not found. Install it or set code on PATH.'
        exit 1
    }
    Write-Host "Opening VS Code with the UniYAML extension: $code"
    & $code --new-window --extensionDevelopmentPath $source $root
    exit 0
}

$version = (
    Select-String -Path (Join-Path $root 'gradle.properties') -Pattern '^mod_version='
).Line -replace '^mod_version=', ''
$target = Join-Path $ExtensionsDir "uniyaml-$version"
New-Item -ItemType Directory -Force $target | Out-Null
Copy-Item (Join-Path $source '*') $target -Recurse -Force

Write-Host "UniYAML extension installed: $target"
Write-Host 'Next steps:'
Write-Host '  1. Open your game folder in VS Code (for example %APPDATA%\.minecraft)'
Write-Host '  2. Open config/uniyaml/scripts/example.yaml'
Write-Host '  3. Completion and squiggles should appear; the language server is found in mods\uniyaml-*.jar'
Write-Host 'If VS Code was already open, run "Developer: Reload Window".'
