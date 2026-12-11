# End-to-end check for the LSP capabilities that were missing before:
# range formatting, on-type formatting, semantic tokens over a range, the three lazy
# resolve methods, workspace diagnostics and workspace/willRenameFiles.
# ASCII-only on purpose: Windows PowerShell reads BOM-less scripts as ANSI.
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
& (Join-Path $PSScriptRoot 'lsp-build.ps1') | Out-Null

$jar = Join-Path $root '.tools\snakeyaml-2.2.jar'
$classes = Join-Path $root 'x-lint\lsp-classes'
$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\java.exe' } else { 'java' }
$utf8 = New-Object Text.UTF8Encoding($false)

# A throwaway workspace: the rename test needs real files on disk to resolve against.
$ws = Join-Path $root 'x-lint\lsp-p1'
$scripts = Join-Path $ws 'config\uniyaml\scripts'
Remove-Item $ws -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory $scripts -Force | Out-Null
[IO.File]::WriteAllText((Join-Path $scripts 'templates.yaml'),
    "_templates:`n  base:`n    type: minecraft:smelting`n", $utf8)
[IO.File]::WriteAllText((Join-Path $scripts 'main.yaml'),
    "part: !include templates.yaml`n", $utf8)

$formatPath = Join-Path $ws 'format.yaml'
$formatUri = ([Uri]$formatPath).AbsoluteUri
$formatText = "recipes:`n    uniyaml:test:`n        type: minecraft:smelting`n"
$onTypePath = Join-Path $ws 'ontype.yaml'
$onTypeUri = ([Uri]$onTypePath).AbsoluteUri
$onTypeText = "recipes:`n  uniyaml:x:`n"
$mainUri = ([Uri](Join-Path $scripts 'main.yaml')).AbsoluteUri
$templatesUri = ([Uri](Join-Path $scripts 'templates.yaml')).AbsoluteUri
$renamedUri = ([Uri](Join-Path $scripts 'renamed.yaml')).AbsoluteUri

function Frame([string]$json) {
    $bytes = [Text.Encoding]::UTF8.GetBytes($json)
    $header = [Text.Encoding]::UTF8.GetBytes("Content-Length: $($bytes.Length)`r`n`r`n")
    return ,@($header + $bytes)
}

function Msg($message) {
    return Frame ($message | ConvertTo-Json -Compress -Depth 20)
}

function Open($uri, $text) {
    return @{ jsonrpc = '2.0'; method = 'textDocument/didOpen'; params = @{
        textDocument = @{ uri = $uri; languageId = 'yaml'; version = 1; text = $text } } }
}

$messages = @()
$messages += Msg @{ jsonrpc = '2.0'; id = 1; method = 'initialize'; params = @{ capabilities = @{} } }
$messages += Msg (Open $formatUri $formatText)
$messages += Msg (Open $onTypeUri $onTypeText)
$messages += Msg @{ jsonrpc = '2.0'; id = 2; method = 'textDocument/rangeFormatting'; params = @{
    textDocument = @{ uri = $formatUri }
    range = @{ start = @{ line = 1; character = 0 }; end = @{ line = 2; character = 24 } }
    options = @{ tabSize = 2; insertSpaces = $true } } }
$messages += Msg @{ jsonrpc = '2.0'; id = 3; method = 'textDocument/onTypeFormatting'; params = @{
    textDocument = @{ uri = $onTypeUri }
    position = @{ line = 2; character = 0 }
    ch = "`n"
    options = @{ tabSize = 2; insertSpaces = $true } } }
$messages += Msg @{ jsonrpc = '2.0'; id = 4; method = 'textDocument/semanticTokens/full'; params = @{
    textDocument = @{ uri = $formatUri } } }
$messages += Msg @{ jsonrpc = '2.0'; id = 5; method = 'textDocument/semanticTokens/range'; params = @{
    textDocument = @{ uri = $formatUri }
    range = @{ start = @{ line = 1; character = 0 }; end = @{ line = 1; character = 20 } } } }
$messages += Msg @{ jsonrpc = '2.0'; id = 6; method = 'codeAction/resolve'; params = @{
    title = 'probe title'; kind = 'quickfix' } }
$messages += Msg @{ jsonrpc = '2.0'; id = 7; method = 'workspace/diagnostic'; params = @{
    previousResultIds = @() } }
$messages += Msg @{ jsonrpc = '2.0'; id = 8; method = 'workspace/willRenameFiles'; params = @{
    files = @(@{ oldUri = $templatesUri; newUri = $renamedUri }) } }
$messages += Msg @{ jsonrpc = '2.0'; id = 9; method = 'shutdown' }
$messages += Msg @{ jsonrpc = '2.0'; method = 'exit' }

$session = New-Object byte[] (($messages | ForEach-Object { $_.Length } | Measure-Object -Sum).Sum)
$offset = 0
foreach ($message in $messages) {
    [Array]::Copy($message, 0, $session, $offset, $message.Length)
    $offset += $message.Length
}
$sessionFile = Join-Path $root 'x-lint\lsp-p1-session.bin'
[IO.File]::WriteAllBytes($sessionFile, $session)

$command = "`"$java`" -Dfile.encoding=UTF-8 -cp `"$classes;$jar`" com.uniyaml.lsp.LspMain --root `"$ws`" < `"$sessionFile`""
$output = cmd /c $command 2>&1 | Out-String

# Content-Length counts UTF-8 bytes while a PowerShell string counts characters, so
# walking the frames by length drifts as soon as a reply contains a CJK diagnostic. Scan
# for the reply by id and cut the JSON object out by brace matching instead.
function Get-JsonLength([string]$text, [int]$start) {
    $depth = 0
    $inString = $false
    $escaped = $false
    for ($i = $start; $i -lt $text.Length; $i++) {
        $c = $text[$i]
        if ($inString) {
            if ($escaped) { $escaped = $false }
            elseif ($c -eq '\') { $escaped = $true }
            elseif ($c -eq '"') { $inString = $false }
            continue
        }
        if ($c -eq '"') { $inString = $true }
        elseif ($c -eq '{' -or $c -eq '[') { $depth++ }
        elseif ($c -eq '}' -or $c -eq ']') {
            $depth--
            if ($depth -eq 0) { return $i - $start + 1 }
        }
    }
    return -1
}

function Get-Reply([string]$text, $id) {
    $needle = '{"jsonrpc":"2.0","id":' + $id + ','
    $start = $text.IndexOf($needle)
    if ($start -lt 0) { return $null }
    $length = Get-JsonLength $text $start
    if ($length -le 0) { return $null }
    return $text.Substring($start, $length) | ConvertFrom-Json
}

function Result($id) {
    $reply = Get-Reply $output $id
    if ($null -eq $reply) { return $null }
    return $reply.result
}

function AsList($value) {
    # The comma keeps PowerShell from unrolling a single-element array on return, which
    # would turn it into a bare object without .Count.
    if ($null -eq $value) { return ,@() }
    return ,@($value)
}

$capabilities = (Result 1).capabilities
$rangeEdits = AsList (Result 2)
$onTypeEdits = AsList (Result 3)
$fullTokens = AsList (Result 4).data
$rangeTokens = AsList (Result 5).data
$resolved = Result 6
$workspaceReport = AsList (Result 7).items
$renameEdit = Result 8

$rangeFirst = if ($rangeEdits.Count -gt 0) { $rangeEdits[0] } else { $null }
$onTypeFirst = if ($onTypeEdits.Count -gt 0) { $onTypeEdits[0] } else { $null }
$workspaceUris = @($workspaceReport | ForEach-Object { $_.uri })
$renameProperty = $null
if ($null -ne $renameEdit -and $null -ne $renameEdit.changes) {
    $renameProperty = $renameEdit.changes.PSObject.Properties | Where-Object { $_.Name -eq $mainUri }
}

$checks = [ordered]@{
    'capability: range formatting' = ($capabilities.documentRangeFormattingProvider -eq $true)
    'capability: on-type formatting' = ($capabilities.documentOnTypeFormattingProvider.firstTriggerCharacter -eq "`n")
    'capability: semantic tokens range' = ($capabilities.semanticTokensProvider.range -eq $true)
    'capability: workspace diagnostics' = ($capabilities.diagnosticProvider.workspaceDiagnostics -eq $true)
    'capability: completion resolve' = ($capabilities.completionProvider.resolveProvider -eq $true)
    'capability: willRename files' = (@($capabilities.workspace.fileOperations.willRename.filters).Count -ge 1)
    'rangeFormatting: one edit' = ($rangeEdits.Count -eq 1)
    'rangeFormatting: start line kept' = ($rangeFirst.range.start.line -eq 1)
    'rangeFormatting: only the selection reindented' = ($rangeFirst.newText -eq "  uniyaml:test:`n    type: minecraft:smelting")
    'onTypeFormatting: indents a block value' = ($onTypeFirst.newText -eq '    ')
    'onTypeFormatting: edit starts at column 0' = ($onTypeFirst.range.start.character -eq 0)
    'semanticTokens/range: non-empty' = ($rangeTokens.Count -gt 0)
    'semanticTokens/range: narrower than full' = ($rangeTokens.Count -lt $fullTokens.Count)
    'codeAction/resolve: echoes the action' = ($resolved.title -eq 'probe title')
    'workspace/diagnostic: has full reports' = (@($workspaceReport | Where-Object { $_.kind -ne 'full' }).Count -eq 0 -and $workspaceReport.Count -gt 0)
    'workspace/diagnostic: covers scripts on disk' = ($workspaceUris -contains $mainUri)
    'willRenameFiles: edits the including file' = ($null -ne $renameProperty)
    'willRenameFiles: new reference text' = ($null -ne $renameProperty -and $renameProperty.Value[0].newText -eq 'renamed.yaml')
}

$failed = $false
foreach ($key in $checks.Keys) {
    $ok = $checks[$key]
    Write-Host ("{0} : {1}" -f $key, $(if ($ok) { 'OK' } else { 'FAILED' }))
    if (-not $ok) { $failed = $true }
}
if ($failed) { Write-Host $output }
if ($failed) { exit 1 }
