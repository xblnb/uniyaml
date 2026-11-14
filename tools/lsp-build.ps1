# 编译语言服务器到 x-lint\lsp-classes（VS Code 扩展把它填进 uniyaml.lspClasspath）。
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$jar = Join-Path $root '.tools\snakeyaml-2.2.jar'
$out = Join-Path $root 'x-lint\lsp-classes'
New-Item -ItemType Directory $out -Force | Out-Null

if (-not (Test-Path $jar)) {
    New-Item -ItemType Directory (Split-Path $jar) -Force | Out-Null
    Invoke-WebRequest -Uri 'https://repo1.maven.org/maven2/org/yaml/snakeyaml/2.2/snakeyaml-2.2.jar' -OutFile $jar
}

$sources = @()
$sources += Get-ChildItem (Join-Path $root 'src\main\java\com\uniyaml\core') -Recurse -Filter *.java |
    ForEach-Object { $_.FullName }
$sources += Get-ChildItem (Join-Path $root 'src\main\java\com\uniyaml\lsp') -Recurse -Filter *.java |
    ForEach-Object { $_.FullName }

$javac = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\javac.exe' } else { 'javac' }
& $javac -encoding UTF-8 -d $out -cp $jar $sources
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

Write-Host "语言服务器已编译到 $out"
Write-Host "VS Code 设置 uniyaml.lspClasspath 为：$out;$jar"
