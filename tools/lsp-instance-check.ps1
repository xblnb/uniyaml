# Check the language server against the real 63-mod snapshot in runs\server, when present.
# Skips (exit 0) on a machine or CI job without that instance, so it never blocks the build.
# ASCII-only on purpose: Windows PowerShell reads BOM-less scripts as ANSI.
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$instance = Join-Path $root 'runs\server\config\uniyaml'
$registry = Join-Path $instance 'registry.json'
if (-not (Test-Path $registry)) {
    Write-Host 'instance check: skipped (runs\server\config\uniyaml\registry.json is absent)'
    exit 0
}

& (Join-Path $PSScriptRoot 'lsp-build.ps1') | Out-Null
$jar = Join-Path $root '.tools\snakeyaml-2.2.jar'
$classes = Join-Path $root 'x-lint\lsp-classes'
$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\java.exe' } else { 'java' }

$docPath = Join-Path $root 'x-lint\lsp-instance\probe.yaml'
$uri = ([Uri]$docPath).AbsoluteUri
$lines = @(
    'structures:',
    '  uniyaml:probe:',
    '    controller: create:',
    '    layers: ["${box(3, 2, 3, ''C'')}"]'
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
# Block id completion for controller:, driven by the real registry snapshot
$messages += Frame ('{"jsonrpc":"2.0","id":2,"method":"textDocument/completion","params":{"textDocument":{"uri":"' + $uri + '"},"position":{"line":2,"character":23}}}')
# Inlay hint evaluates box(3,2,3) against the real workspace
$messages += Frame ('{"jsonrpc":"2.0","id":3,"method":"textDocument/inlayHint","params":{"textDocument":{"uri":"' + $uri + '"},"range":{"start":{"line":0,"character":0},"end":{"line":4,"character":0}}}}')
$messages += Frame '{"jsonrpc":"2.0","id":4,"method":"shutdown"}'
$messages += Frame '{"jsonrpc":"2.0","method":"exit"}'

$session = New-Object byte[] (($messages | ForEach-Object { $_.Length } | Measure-Object -Sum).Sum)
$offset = 0
foreach ($message in $messages) {
    [Array]::Copy($message, 0, $session, $offset, $message.Length)
    $offset += $message.Length
}
$sessionFile = Join-Path $root 'x-lint\lsp-instance-session.bin'
[IO.File]::WriteAllBytes($sessionFile, $session)

$wsRoot = Join-Path $root 'runs\server'
$command = "`"$java`" -Dfile.encoding=UTF-8 -cp `"$classes;$jar`" com.uniyaml.lsp.LspMain --root `"$wsRoot`" < `"$sessionFile`""
$output = cmd /c $command 2>&1 | Out-String

$checks = [ordered]@{
    'completion: modded block ids' = ($output.Contains('"label":"ae2:') -or $output.Contains('"label":"mekanism:') -or $output.Contains('"label":"create:'))
    'inlayHint: generated size' = $output.Contains('3x2x3')
}
$failed = $false
foreach ($key in $checks.Keys) {
    $ok = $checks[$key]
    Write-Host ("{0} : {1}" -f $key, $(if ($ok) { 'OK' } else { 'FAILED' }))
    if (-not $ok) { $failed = $true }
}
if ($failed) { Write-Host $output }
if ($failed) { exit 1 }
