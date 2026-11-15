# Exercise completion / hover / definition through the real LSP server.
# ASCII-only on purpose: Windows PowerShell reads BOM-less scripts as ANSI.
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
& (Join-Path $PSScriptRoot 'lsp-build.ps1') | Out-Null

$jar = Join-Path $root '.tools\snakeyaml-2.2.jar'
$classes = Join-Path $root 'x-lint\lsp-classes'
$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\java.exe' } else { 'java' }

$demo = Join-Path $root 'demo\uniyaml\playground.yaml'
$text = [IO.File]::ReadAllText($demo, [Text.Encoding]::UTF8)
$jsonText = $text.Replace('\', '\\').Replace('"', '\"').Replace("`r", '').Replace("`n", '\n')
$uri = 'file:///E:/Uniyaml/demo/uniyaml/playground.yaml'

function Frame([string]$json) {
    $bytes = [Text.Encoding]::UTF8.GetBytes($json)
    $header = [Text.Encoding]::UTF8.GetBytes("Content-Length: $($bytes.Length)`r`n`r`n")
    return ,@($header + $bytes)
}

# 0-based lines in the demo file:
#  5 recipes:             -> hover directive
#  2 minecraft:smelting   -> hover recipe type
# 10 typo_field: true     -> completion inside recipe body (type at line 7)
# 13 template: base_smelt -> completion + definition of the template
$didOpen = '{"jsonrpc":"2.0","method":"textDocument/didOpen","params":{"textDocument":{"uri":"' + $uri + '","languageId":"yaml","version":1,"text":"' + $jsonText + '"}}}'
$completion = '{"jsonrpc":"2.0","id":3,"method":"textDocument/completion","params":{"textDocument":{"uri":"' + $uri + '"},"position":{"line":10,"character":6}}}'
$templateCompletion = '{"jsonrpc":"2.0","id":4,"method":"textDocument/completion","params":{"textDocument":{"uri":"' + $uri + '"},"position":{"line":13,"character":24}}}'
$hoverDirective = '{"jsonrpc":"2.0","id":5,"method":"textDocument/hover","params":{"textDocument":{"uri":"' + $uri + '"},"position":{"line":5,"character":2}}}'
$hoverType = '{"jsonrpc":"2.0","id":6,"method":"textDocument/hover","params":{"textDocument":{"uri":"' + $uri + '"},"position":{"line":2,"character":20}}}'
$definition = '{"jsonrpc":"2.0","id":7,"method":"textDocument/definition","params":{"textDocument":{"uri":"' + $uri + '"},"position":{"line":13,"character":24}}}'

# Cross-file template: templates.yaml defines cross_tpl, use.yaml references it.
$tplUri = 'file:///E:/Uniyaml/x-lint/lsp-fixtures/templates.yaml'
$useUri = 'file:///E:/Uniyaml/x-lint/lsp-fixtures/use.yaml'
$tplText = '_templates:\n  cross_tpl:\n    type: minecraft:smelting\n'
$useText = 'recipes:\n  uniyaml:cross:\n    template: cross_tpl\n    ingredient: {item: minecraft:iron_ore}\n    result: {id: minecraft:iron_ingot}\n'
$openTpl = '{"jsonrpc":"2.0","method":"textDocument/didOpen","params":{"textDocument":{"uri":"' + $tplUri + '","languageId":"yaml","version":1,"text":"' + $tplText + '"}}}'
$openUse = '{"jsonrpc":"2.0","method":"textDocument/didOpen","params":{"textDocument":{"uri":"' + $useUri + '","languageId":"yaml","version":1,"text":"' + $useText + '"}}}'
$crossDefinition = '{"jsonrpc":"2.0","id":8,"method":"textDocument/definition","params":{"textDocument":{"uri":"' + $useUri + '"},"position":{"line":2,"character":20}}}'
$messages = @()
$messages += Frame '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}'
$messages += Frame $didOpen
$messages += Frame $completion
$messages += Frame $templateCompletion
$messages += Frame $hoverDirective
$messages += Frame $hoverType
$messages += Frame $definition
$messages += Frame $openTpl
$messages += Frame $openUse
$messages += Frame $crossDefinition
$messages += Frame '{"jsonrpc":"2.0","id":2,"method":"shutdown"}'
$messages += Frame '{"jsonrpc":"2.0","method":"exit"}'

$session = New-Object byte[] (($messages | ForEach-Object { $_.Length } | Measure-Object -Sum).Sum)
$offset = 0
foreach ($message in $messages) {
    [Array]::Copy($message, 0, $session, $offset, $message.Length)
    $offset += $message.Length
}
$sessionFile = Join-Path $root 'x-lint\lsp-features-session.bin'
[IO.File]::WriteAllBytes($sessionFile, $session)

$recipes = Join-Path $root 'runs\server\config\uniyaml\recipes.json'
$contracts = Join-Path $root 'runs\server\config\uniyaml\contracts'
$command = "`"$java`" -Dfile.encoding=UTF-8 -cp `"$classes;$jar`" com.uniyaml.lsp.LspMain --root `"$root`" --recipes `"$recipes`" --contracts `"$contracts`" < `"$sessionFile`""
$output = cmd /c $command 2>&1 | Out-String

$checks = [ordered]@{
    'completion: cookingtime field' = $output.Contains('"label":"cookingtime"')
    'completion: template name' = $output.Contains('"label":"base_smelt"')
    'hover: directive doc' = $output.Contains('**recipes**')
    'hover: recipe type' = $output.Contains('smelting')
    'definition: template location' = $output.Contains('"line":1') -and $output.Contains($uri)
    'definition: cross-file template' = $output.Contains('lsp-fixtures/templates.yaml')
}
$failed = $false
foreach ($key in $checks.Keys) {
    $ok = $checks[$key]
    Write-Host ("{0} : {1}" -f $key, $(if ($ok) { 'OK' } else { 'MISSING' }))
    if (-not $ok) { $failed = $true }
}
if ($failed) { Write-Host $output }
if ($failed) { exit 1 }
