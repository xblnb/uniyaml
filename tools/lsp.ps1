# UniYAML 语言服务器（VS Code 用）。编译 core + lsp 并以 stdio 运行。
# 用法：.\tools\lsp.ps1 --root <工程目录>
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$jar = Join-Path $root '.tools\snakeyaml-2.2.jar'
if (-not (Test-Path $jar)) {
    New-Item -ItemType Directory (Split-Path $jar) -Force | Out-Null
    Invoke-WebRequest -Uri 'https://repo1.maven.org/maven2/org/yaml/snakeyaml/2.2/snakeyaml-2.2.jar' -OutFile $jar
}

$out = Join-Path $root 'x-lint\lsp-classes'
New-Item -ItemType Directory $out -Force | Out-Null

$sources = Get-ChildItem (Join-Path $root 'src\main\java\com\uniyaml\core'),
                          (Join-Path $root 'src\main\java\com\uniyaml\lsp') `
                      -Recurse -Filter *.java | ForEach-Object { $_.FullName }

$javac = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\javac.exe' } else { 'javac' }
$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\java.exe' } else { 'java' }

& $javac -encoding UTF-8 -d $out -cp $jar $sources
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

& $java '-Dstdout.encoding=UTF-8' '-Dstderr.encoding=UTF-8' -cp "$out;$jar" `
    com.uniyaml.lsp.LspMain @args
exit $LASTEXITCODE
