# LSP smoke test: frame initialize/didOpen/codeAction into a session file, pipe it into
# the language server, and check the output contains diagnostics and quick fixes.
# ASCII-only on purpose: Windows PowerShell reads BOM-less scripts as ANSI.
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$jar = Join-Path $root '.tools\snakeyaml-2.2.jar'
$out = Join-Path $root 'x-lint\lsp-classes'
New-Item -ItemType Directory $out -Force | Out-Null

$sources = @()
$sources += Get-ChildItem (Join-Path $root 'src\main\java\com\uniyaml\core') -Recurse -Filter *.java |
    ForEach-Object { $_.FullName }
$sources += Get-ChildItem (Join-Path $root 'src\main\java\com\uniyaml\lsp') -Recurse -Filter *.java |
    ForEach-Object { $_.FullName }

$javac = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\javac.exe' } else { 'javac' }
$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\java.exe' } else { 'java' }
& $javac -encoding UTF-8 -d $out -cp $jar $sources
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

function Frame([string]$json) {
    $bytes = [Text.Encoding]::UTF8.GetBytes($json)
    $header = [Text.Encoding]::UTF8.GetBytes("Content-Length: $($bytes.Length)`r`n`r`n")
    return ,@($header + $bytes)
}

$doc = "recipe_remove:`n  - id: minecraft:torch`n"
$docJson = $doc.Replace('\', '\\').Replace('"', '\"').Replace("`n", '\n').Replace("`r", '')

# \u5faa\u73af\u4f9d\u8d56 = the cycle marker text the server looks for.
$cycleMessage = '\u5faa\u73af\u4f9d\u8d56: A \u21c4 B'
$messages = @()
$messages += Frame '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}'
$messages += Frame ('{"jsonrpc":"2.0","method":"textDocument/didOpen","params":{"textDocument":{"uri":"file:///E:/Uniyaml/scripts/probe.yaml","text":"' + $docJson + '"}}}')
$messages += Frame ('{"jsonrpc":"2.0","id":3,"method":"textDocument/codeAction","params":{"textDocument":{"uri":"file:///E:/Uniyaml/scripts/probe.yaml"},"range":{"start":{"line":0,"character":0},"end":{"line":1,"character":5}},"context":{"diagnostics":[{"code":"UY042","range":{"start":{"line":1,"character":4},"end":{"line":1,"character":20}},"message":"orphan warning"},{"code":"UY043","range":{"start":{"line":0,"character":0},"end":{"line":0,"character":3}},"message":"' + $cycleMessage + '"}]}}}')
$messages += Frame '{"jsonrpc":"2.0","id":2,"method":"shutdown"}'
$messages += Frame '{"jsonrpc":"2.0","method":"exit"}'

$session = New-Object byte[] (($messages | ForEach-Object { $_.Length } | Measure-Object -Sum).Sum)
$offset = 0
foreach ($message in $messages) {
    [Array]::Copy($message, 0, $session, $offset, $message.Length)
    $offset += $message.Length
}

$sessionFile = Join-Path $root 'x-lint\lsp-session.bin'
[IO.File]::WriteAllBytes($sessionFile, $session)

$command = "`"$java`" -Dfile.encoding=UTF-8 -cp `"$out;$jar`" com.uniyaml.lsp.LspMain < `"$sessionFile`""
$text = cmd /c $command 2>&1 | Out-String
$initOk = $text.Contains('textDocumentSync')
$codeActionOk = $text.Contains('allow_orphans: true') -and $text.Contains('allowed_cycles')

Write-Host ("initialize response : {0}" -f $(if ($initOk) { 'OK' } else { 'FAILED' }))
Write-Host ("code actions        : {0}" -f $(if ($codeActionOk) { 'OK' } else { 'FAILED' }))
if (-not $codeActionOk) { Write-Host $text }

if (-not ($initOk -and $codeActionOk)) { exit 1 }
