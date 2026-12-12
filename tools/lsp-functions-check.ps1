# End-to-end check for compile-time functions and structure editing in the language server:
# function completion inside ${, function hover, evaluated-value inlay hints, and field
# completion inside a structures: body.
# ASCII-only on purpose: Windows PowerShell reads BOM-less scripts as ANSI.
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
& (Join-Path $PSScriptRoot 'lsp-build.ps1') | Out-Null

$jar = Join-Path $root '.tools\snakeyaml-2.2.jar'
$classes = Join-Path $root 'x-lint\lsp-classes'
$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\java.exe' } else { 'java' }

$docPath = Join-Path $root 'x-lint\lsp-fn\doc.yaml'
$uri = ([Uri]$docPath).AbsoluteUri
$lines = @(
    'structures:',
    '  uniyaml:rune_circle:',
    '    controller: minecraft:stone',
    '    layers:',
    '      - "${ring(2, ''R'')}"',
    '    palette:',
    '      R: minecraft:stone',
    '    co:',
    'vars:',
    '  tag: ab',
    'datapack:',
    '  data/uniyaml/t.json:',
    '    name: "${upper(tag)}"'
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
# Function names right after ${
$messages += Frame ('{"jsonrpc":"2.0","id":2,"method":"textDocument/completion","params":{"textDocument":{"uri":"' + $uri + '"},"position":{"line":4,"character":11}}}')
# Field names inside a structure body
$messages += Frame ('{"jsonrpc":"2.0","id":3,"method":"textDocument/completion","params":{"textDocument":{"uri":"' + $uri + '"},"position":{"line":7,"character":6}}}')
# Hover over the function name
$messages += Frame ('{"jsonrpc":"2.0","id":4,"method":"textDocument/hover","params":{"textDocument":{"uri":"' + $uri + '"},"position":{"line":4,"character":13}}}')
# Inlay hints evaluate the call
$messages += Frame ('{"jsonrpc":"2.0","id":5,"method":"textDocument/inlayHint","params":{"textDocument":{"uri":"' + $uri + '"},"range":{"start":{"line":0,"character":0},"end":{"line":13,"character":0}}}}')
# Pull diagnostics: the calls must not be reported as errors
$messages += Frame ('{"jsonrpc":"2.0","id":6,"method":"textDocument/diagnostic","params":{"textDocument":{"uri":"' + $uri + '"}}}')
$messages += Frame '{"jsonrpc":"2.0","id":7,"method":"shutdown"}'
$messages += Frame '{"jsonrpc":"2.0","method":"exit"}'

$session = New-Object byte[] (($messages | ForEach-Object { $_.Length } | Measure-Object -Sum).Sum)
$offset = 0
foreach ($message in $messages) {
    [Array]::Copy($message, 0, $session, $offset, $message.Length)
    $offset += $message.Length
}
$sessionFile = Join-Path $root 'x-lint\lsp-fn-session.bin'
[IO.File]::WriteAllBytes($sessionFile, $session)

$command = "`"$java`" -Dfile.encoding=UTF-8 -cp `"$classes;$jar`" com.uniyaml.lsp.LspMain --root `"$root`" < `"$sessionFile`""
$output = cmd /c $command 2>&1 | Out-String

$checks = [ordered]@{
    'completion: function names' = ($output.Contains('"label":"upper(') -and $output.Contains('"label":"ring('))
    'completion: structure fields' = $output.Contains('"label":"controller"')
    'hover: function signature' = ($output.Contains('ring(radius') -and $output.Contains('thickness'))
    'inlayHint: evaluated size' = $output.Contains('5x1x5')
    'diagnostics: no unknown function' = -not $output.Contains('"code":"UY140"')
    'diagnostics: no undefined variable' = -not $output.Contains('"code":"UY113"')
}
$failed = $false
foreach ($key in $checks.Keys) {
    $ok = $checks[$key]
    Write-Host ("{0} : {1}" -f $key, $(if ($ok) { 'OK' } else { 'FAILED' }))
    if (-not $ok) { $failed = $true }
}
if ($failed) { Write-Host $output }
if ($failed) { exit 1 }
