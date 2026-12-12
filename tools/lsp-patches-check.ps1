# Completion probe for the scalar-map patch directives: items_patch, blocks_patch and
# entity_attributes. ASCII-only on purpose.
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
& (Join-Path $PSScriptRoot 'lsp-build.ps1') | Out-Null

$jar = Join-Path $root '.tools\snakeyaml-2.2.jar'
$classes = Join-Path $root 'x-lint\lsp-classes'
$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\java.exe' } else { 'java' }

$docPath = Join-Path $root 'x-lint\lsp-patches\doc.yaml'
$uri = ([Uri]$docPath).AbsoluteUri
$lines = @(
    'blocks_patch:',
    '  minecraft:stone:',
    '    har',
    '    sound: st',
    'entity_attributes:',
    '  minecraft:zombie:',
    '    max_',
    '  minecraft:creeper:',
    '    armor',
    'items_patch:',
    '  minecraft:iron_sword:',
    '    max_s'
)
$text = ($lines -join "`n") + "`n"
$jsonText = $text.Replace('\', '\\').Replace('"', '\"').Replace("`r", '').Replace("`n", '\n')

function Frame([string]$json) {
    $bytes = [Text.Encoding]::UTF8.GetBytes($json)
    $header = [Text.Encoding]::UTF8.GetBytes("Content-Length: $($bytes.Length)`r`n`r`n")
    return ,@($header + $bytes)
}

$messages = @()
$messages += Frame '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}'
$messages += Frame ('{"jsonrpc":"2.0","method":"textDocument/didOpen","params":{"textDocument":{"uri":"' + $uri + '","languageId":"yaml","version":1,"text":"' + $jsonText + '"}}}')
# hardness field of a block patch
$messages += Frame ('{"jsonrpc":"2.0","id":2,"method":"textDocument/completion","params":{"textDocument":{"uri":"' + $uri + '"},"position":{"line":2,"character":7}}}')
# sound value
$messages += Frame ('{"jsonrpc":"2.0","id":3,"method":"textDocument/completion","params":{"textDocument":{"uri":"' + $uri + '"},"position":{"line":3,"character":13}}}')
# attribute name
$messages += Frame ('{"jsonrpc":"2.0","id":4,"method":"textDocument/completion","params":{"textDocument":{"uri":"' + $uri + '"},"position":{"line":6,"character":8}}}')
# item patch field
$messages += Frame ('{"jsonrpc":"2.0","id":5,"method":"textDocument/completion","params":{"textDocument":{"uri":"' + $uri + '"},"position":{"line":11,"character":9}}}')
$messages += Frame '{"jsonrpc":"2.0","id":6,"method":"shutdown"}'
$messages += Frame '{"jsonrpc":"2.0","method":"exit"}'

$session = New-Object byte[] (($messages | ForEach-Object { $_.Length } | Measure-Object -Sum).Sum)
$offset = 0
foreach ($message in $messages) {
    [Array]::Copy($message, 0, $session, $offset, $message.Length)
    $offset += $message.Length
}
$sessionFile = Join-Path $root 'x-lint\lsp-patches-session.bin'
New-Item -ItemType Directory -Force (Split-Path -Parent $sessionFile) | Out-Null
New-Item -ItemType Directory -Force (Split-Path -Parent $docPath) | Out-Null
[IO.File]::WriteAllText($docPath, $text, [Text.UTF8Encoding]::new($false))
[IO.File]::WriteAllBytes($sessionFile, $session)

$command = "`"$java`" -Dfile.encoding=UTF-8 -cp `"$classes;$jar`" com.uniyaml.lsp.LspMain --root `"$root`" < `"$sessionFile`""
$output = cmd /c $command 2>&1 | Out-String

$checks = [ordered]@{
    'completion: blocks_patch field' = $output.Contains('"label":"hardness"')
    'completion: blocks_patch sound value' = $output.Contains('"label":"stone"')
    'completion: entity_attributes attribute' = $output.Contains('"label":"max_health"')
    'completion: items_patch field' = $output.Contains('"label":"max_stack_size"')
}
$failed = $false
foreach ($key in $checks.Keys) {
    $ok = $checks[$key]
    Write-Host ("{0} : {1}" -f $key, $(if ($ok) { 'OK' } else { 'FAILED' }))
    if (-not $ok) { $failed = $true }
}
if ($failed) { Write-Host $output }
if ($failed) { exit 1 }
