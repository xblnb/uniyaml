# LSP 冒烟测试：编译 core+lsp+探针，跑一次 initialize/didOpen，校验 UY002 诊断。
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
$sources += (Join-Path $root 'tools\LspProbe.java')

$javac = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\javac.exe' } else { 'javac' }
$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\java.exe' } else { 'java' }

& $javac -encoding UTF-8 -d $out -cp $jar $sources
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

& $java '-Dstdout.encoding=UTF-8' '-Dstderr.encoding=UTF-8' -cp "$out;$jar" LspProbe
exit $LASTEXITCODE
