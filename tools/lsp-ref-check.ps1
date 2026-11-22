# Editor-parity check for reference integrity: the LSP must
#   1) flag genuinely unknown item ids (UY040),
#   2) NOT flag ids declared in the same document (items / tags), and
#   3) put the diagnostic on the value line, not on the recipe header.
#   .\tools\lsp-ref-check.ps1
# ASCII-only on purpose: Windows PowerShell reads BOM-less scripts as ANSI.
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$version = (
    Select-String -Path (Join-Path $root 'gradle.properties') -Pattern '^mod_version='
).Line -replace '^mod_version=', ''
$jar = Join-Path $root "build\libs\uniyaml-$version.jar"
if (-not (Test-Path $jar)) {
    Write-Output "jar not found: $jar"
    exit 1
}
$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\java.exe' } else { 'java' }

# A tiny synthetic instance so the LSP has a registry snapshot to check against.
$instance = Join-Path $root 'x-lint\lsp-ref-instance'
if (Test-Path $instance) {
    Remove-Item $instance -Recurse -Force
}
$config = Join-Path $instance 'config\uniyaml'
$scripts = Join-Path $config 'scripts'
New-Item -ItemType Directory -Force $scripts | Out-Null
$registry = '{"items":["minecraft:stone","minecraft:stick"],"blocks":[],"itemTags":[],"blockTags":[]}'
[IO.File]::WriteAllText((Join-Path $config 'registry.json'), $registry, (New-Object System.Text.UTF8Encoding($false)))

$doc = @'
items:
  uniyaml:new_thing:
    texture: minecraft:item/stick
tags:
  item:
    uniyaml:new_tag:
      add: [minecraft:stone]
recipes:
  uniyaml:r1:
    type: minecraft:crafting_shapeless
    ingredients: [uniyaml:new_thing, "#uniyaml:new_tag", minecraft:ston]
    result: {id: minecraft:stick}
'@
$docJson = $doc.Replace('\', '\\').Replace('"', '\"').Replace("`r", '').Replace("`n", '\n')
$uri = 'file:///' + $instance.Replace('\', '/') + '/config/uniyaml/scripts/probe.yaml'

function Frame([string]$json) {
    $bytes = [Text.Encoding]::UTF8.GetBytes($json)
    $header = [Text.Encoding]::UTF8.GetBytes("Content-Length: $($bytes.Length)`r`n`r`n")
    return ,@($header + $bytes)
}

$messages = @()
$messages += Frame '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}'
$messages += Frame ('{"jsonrpc":"2.0","method":"textDocument/didOpen","params":{"textDocument":{"uri":"' + $uri + '","languageId":"yaml","text":"' + $docJson + '"}}}')
$messages += Frame '{"jsonrpc":"2.0","id":2,"method":"shutdown"}'

$session = New-Object byte[] (($messages | ForEach-Object { $_.Length } | Measure-Object -Sum).Sum)
$offset = 0
foreach ($message in $messages) {
    [Array]::Copy($message, 0, $session, $offset, $message.Length)
    $offset += $message.Length
}
$sessionFile = Join-Path $root 'x-lint\lsp-ref-session.bin'
[IO.File]::WriteAllBytes($sessionFile, $session)

$command = "`"$java`" -Dfile.encoding=UTF-8 -cp `"$jar`" com.uniyaml.lsp.LspMain --root `"$instance`" < `"$sessionFile`""
$text = cmd /c $command 2>&1 | Out-String

$unknownFlagged = $text.Contains('UY040') -and $text.Contains('minecraft:ston')
$declaredItemOk = -not $text.Contains('uniyaml:new_thing')
$declaredTagOk = -not $text.Contains('UY041')
# The typo is on 1-based line 11 -> 0-based line 10.
$spanOk = $text -match '"line":10'

Write-Output ("unknown item flagged  : {0}" -f $(if ($unknownFlagged) { 'OK' } else { 'FAILED' }))
Write-Output ("declared item skipped : {0}" -f $(if ($declaredItemOk) { 'OK' } else { 'FAILED' }))
Write-Output ("declared tag skipped  : {0}" -f $(if ($declaredTagOk) { 'OK' } else { 'FAILED' }))
Write-Output ("diagnostic on value   : {0}" -f $(if ($spanOk) { 'OK' } else { 'FAILED' }))

if (-not ($unknownFlagged -and $declaredItemOk -and $declaredTagOk -and $spanOk)) {
    Write-Output '--- server output ---'
    Write-Output $text
    exit 1
}
