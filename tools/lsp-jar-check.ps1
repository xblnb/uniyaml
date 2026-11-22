# One-jar LSP smoke test: prove the language server runs from the published mod jar
# alone (SnakeYAML is embedded), so the VS Code extension can auto-detect it.
#   .\tools\lsp-jar-check.ps1 [path\to\uniyaml.jar]
# ASCII-only on purpose: Windows PowerShell reads BOM-less scripts as ANSI.
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$jar = if ($args.Count -ge 1) {
    $args[0]
} else {
    Get-ChildItem (Join-Path $root 'build\libs') -Filter 'uniyaml-*.jar' -ErrorAction SilentlyContinue |
        Where-Object { $_.Name -notmatch 'sources|javadoc' } |
        Sort-Object LastWriteTime -Descending |
        Select-Object -First 1 -ExpandProperty FullName
}
if (-not (Test-Path $jar)) {
    Write-Output "jar not found: $jar"
    exit 1
}

$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\java.exe' } else { 'java' }

function Frame([string]$json) {
    $bytes = [Text.Encoding]::UTF8.GetBytes($json)
    $header = [Text.Encoding]::UTF8.GetBytes("Content-Length: $($bytes.Length)`r`n`r`n")
    return ,@($header + $bytes)
}

# A file a beginner might write: wrong field name and a missing required field.
$doc = "recipes:`n  uniyaml:my_torch:`n    type: minecraft:crafting_shapeless`n    ingredientz: [minecraft:coal, minecraft:stick]`n    result: {item: minecraft:torch}`n"
$docJson = $doc.Replace('\', '\\').Replace('"', '\"').Replace("`n", '\n').Replace("`r", '')

$messages = @()
$messages += Frame '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}'
$messages += Frame ('{"jsonrpc":"2.0","method":"textDocument/didOpen","params":{"textDocument":{"uri":"file:///E:/Uniyaml/tmp-newbie.yaml","text":"' + $docJson + '"}}}')
# Completion inside `type: ` -> recipe types; at file start -> directives.
$messages += Frame '{"jsonrpc":"2.0","id":2,"method":"textDocument/completion","params":{"textDocument":{"uri":"file:///E:/Uniyaml/tmp-newbie.yaml"},"position":{"line":2,"character":14}}}'
$messages += Frame '{"jsonrpc":"2.0","id":3,"method":"textDocument/completion","params":{"textDocument":{"uri":"file:///E:/Uniyaml/tmp-newbie.yaml"},"position":{"line":0,"character":0}}}'
$messages += Frame '{"jsonrpc":"2.0","id":4,"method":"shutdown"}'
$messages += Frame '{"jsonrpc":"2.0","method":"exit"}'

$session = New-Object byte[] (($messages | ForEach-Object { $_.Length } | Measure-Object -Sum).Sum)
$offset = 0
foreach ($message in $messages) {
    [Array]::Copy($message, 0, $session, $offset, $message.Length)
    $offset += $message.Length
}
$sessionFile = Join-Path $root 'x-lint\lsp-jar-session.bin'
[IO.File]::WriteAllBytes($sessionFile, $session)

$command = "`"$java`" -Dfile.encoding=UTF-8 -cp `"$jar`" com.uniyaml.lsp.LspMain --root `"$root`" < `"$sessionFile`""
$text = cmd /c $command 2>&1 | Out-String

$initOk = $text.Contains('textDocumentSync')
$diagnosticsOk = $text.Contains('publishDiagnostics') -and $text.Contains('UY')
$typeOk = $text.Contains('minecraft:crafting_shapeless')
$directiveOk = $text.Contains('"label":"datapack:"') -or $text.Contains('"label": "datapack:"')

Write-Output ("one-jar initialize   : {0}" -f $(if ($initOk) { 'OK' } else { 'FAILED' }))
Write-Output ("validation diagnosis : {0}" -f $(if ($diagnosticsOk) { 'OK' } else { 'FAILED' }))
Write-Output ("recipe type complete : {0}" -f $(if ($typeOk) { 'OK' } else { 'FAILED' }))
Write-Output ("directive completion : {0}" -f $(if ($directiveOk) { 'OK' } else { 'FAILED' }))

if (-not ($initOk -and $diagnosticsOk -and $typeOk -and $directiveOk)) {
    Write-Output '--- server output ---'
    Write-Output $text
    exit 1
}
