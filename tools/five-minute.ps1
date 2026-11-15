# End-to-end "first five minutes" check, using only what a new player sees.
#   .\tools\five-minute.ps1
# 1) scaffold exactly what first launch writes (config/uniyaml/scripts/example.yaml)
# 2) the only edit a beginner must make: one number
# 3) offline lint + emitted recipe JSON
# 4) editor completion/validation from the mod jar alone
# ASCII-only on purpose: Windows PowerShell reads BOM-less scripts as ANSI.
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$tmp = Join-Path $root 'x-lint\five-minute'
if (Test-Path $tmp) {
    Remove-Item $tmp -Recurse -Force
}
$scripts = Join-Path $tmp 'scripts'
$watch = [Diagnostics.Stopwatch]::StartNew()

$scaffold = & (Join-Path $PSScriptRoot 'lint.ps1') --scaffold $scripts 2>&1 | Out-String
$file = Join-Path $scripts 'example.yaml'
if (-not (Test-Path $file)) {
    Write-Host 'scaffold failed:'
    Write-Host $scaffold
    exit 1
}

$text = [IO.File]::ReadAllText($file)
$hasSchema = $text.Contains('$schema=../uniyaml.schema.json')
$hasReload = $text.Contains('/uniyaml reload')
$hasRecipe = $text.Contains('recipes:')

# What a beginner does after reading the comments in the file: change one number.
$edited = $text.Replace('count: 1', 'count: 4')
if ($edited -eq $text) {
    Write-Host 'edit anchor "count: 1" not found'
    exit 1
}
[IO.File]::WriteAllText($file, $edited, (New-Object System.Text.UTF8Encoding($false)))

$emit = Join-Path $tmp 'emit'
$lintOut = & (Join-Path $PSScriptRoot 'lint.ps1') --emit $emit $scripts 2>&1 | Out-String
$lintOk = -not ($lintOut -match 'error\[')
$recipeFile = Join-Path $emit 'data\uniyaml\recipe\quickstart_torch.json'
$recipe = if (Test-Path $recipeFile) { Get-Content $recipeFile -Raw } else { '' }
$countOk = $recipe.Contains('"count": 4')

$lspOut = & (Join-Path $PSScriptRoot 'lsp-jar-check.ps1') 2>&1 | Out-String
$lspOk = ($lspOut -match 'one-jar initialize\s*:\s*OK') -and
         ($lspOut -match 'validation diagnosis\s*:\s*OK') -and
         ($lspOut -match 'recipe type complete\s*:\s*OK') -and
         ($lspOut -match 'directive completion\s*:\s*OK')

$watch.Stop()
Write-Host ''
Write-Host ("scaffold has schema/reload/recipe : {0}" -f $(if ($hasSchema -and $hasReload -and $hasRecipe) { 'OK' } else { 'FAILED' }))
Write-Host ("one-line edit -> clean lint       : {0}" -f $(if ($lintOk) { 'OK' } else { 'FAILED' }))
Write-Host ("emitted recipe count 4            : {0}" -f $(if ($countOk) { 'OK' } else { 'FAILED' }))
Write-Host ("LSP completion + validation       : {0}" -f $(if ($lspOk) { 'OK' } else { 'FAILED' }))
Write-Host ("tooling time (3 JVM runs)         : {0:N1}s" -f $watch.Elapsed.TotalSeconds)

if (-not ($hasSchema -and $hasReload -and $hasRecipe -and $lintOk -and $countOk -and $lspOk)) {
    Write-Host '--- lint output ---'
    Write-Host $lintOut
    Write-Host '--- lsp output ---'
    Write-Host $lspOut
    exit 1
}
Write-Host 'FIVE-MINUTE: OK'
