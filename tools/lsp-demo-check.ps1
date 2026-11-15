# Offline check that the demo file produces the expected diagnostics through the
# real LSP server (no GUI needed). ASCII-only: Windows PowerShell reads BOM-less
# scripts as ANSI.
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

$messages = @()
$messages += Frame '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}'
$messages += Frame ('{"jsonrpc":"2.0","method":"textDocument/didOpen","params":{"textDocument":{"uri":"' + $uri + '","languageId":"yaml","version":1,"text":"' + $jsonText + '"}}}')
$messages += Frame '{"jsonrpc":"2.0","id":2,"method":"shutdown"}'
$messages += Frame '{"jsonrpc":"2.0","method":"exit"}'

$session = New-Object byte[] (($messages | ForEach-Object { $_.Length } | Measure-Object -Sum).Sum)
$offset = 0
foreach ($message in $messages) {
    [Array]::Copy($message, 0, $session, $offset, $message.Length)
    $offset += $message.Length
}
$sessionFile = Join-Path $root 'x-lint\lsp-demo-session.bin'
[IO.File]::WriteAllBytes($sessionFile, $session)

$recipes = Join-Path $root 'runs\server\config\uniyaml\recipes.json'
$contracts = Join-Path $root 'runs\server\config\uniyaml\contracts'
$command = "`"$java`" -Dfile.encoding=UTF-8 -cp `"$classes;$jar`" com.uniyaml.lsp.LspMain --root `"$root`" --recipes `"$recipes`" --contracts `"$contracts`" < `"$sessionFile`""
$text = cmd /c $command 2>&1 | Out-String

$checks = [ordered]@{
    'UY002 unknown field' = $text.Contains('UY002')
    'UY044 missing template' = $text.Contains('UY044')
    'UY042 removal warning' = $text.Contains('UY042')
}
$failed = $false
foreach ($key in $checks.Keys) {
    $ok = $checks[$key]
    Write-Host ("{0} : {1}" -f $key, $(if ($ok) { 'OK' } else { 'MISSING' }))
    if (-not $ok) { $failed = $true }
}
if ($failed) { Write-Host $text }
if ($failed) { exit 1 }
