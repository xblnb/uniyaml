# Build the language server and open VS Code with the UniYAML extension loaded
# from source (no marketplace install needed).
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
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
Write-Host 'Try demo\uniyaml\playground.yaml:'
Write-Host '  - red squiggles on typo_field / template'
Write-Host '  - quick fix (lightbulb) on the recipe_remove block'

& $code --new-window --extensionDevelopmentPath (Join-Path $root 'vscode') $root
