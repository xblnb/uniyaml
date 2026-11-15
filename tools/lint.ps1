# Offline lint for UniYAML scripts. No Minecraft, no Gradle needed.
# Usage:
#   .\tools\lint.ps1                     lint examples\scripts
#   .\tools\lint.ps1 <path> [<path>...]  lint specific files/dirs
#   .\tools\lint.ps1 --schema            print the generated JSON Schema
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$jar = Join-Path $root '.tools\snakeyaml-2.2.jar'

if (-not (Test-Path $jar)) {
    New-Item -ItemType Directory (Split-Path $jar) -Force | Out-Null
    Write-Host 'Downloading SnakeYAML 2.2 from Maven Central...'
    Invoke-WebRequest -Uri 'https://repo1.maven.org/maven2/org/yaml/snakeyaml/2.2/snakeyaml-2.2.jar' -OutFile $jar
}

$out = Join-Path $root 'x-lint\classes'
New-Item -ItemType Directory $out -Force | Out-Null

$sources = Get-ChildItem (Join-Path $root 'src\main\java\com\uniyaml\core'),
                          (Join-Path $root 'src\main\java\com\uniyaml\cli'),
                          (Join-Path $root 'src\main\java\com\uniyaml\api') `
                      -Recurse -Filter *.java | ForEach-Object { $_.FullName }

$javac = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\javac.exe' } else { 'javac' }
$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\java.exe' } else { 'java' }

$previousEncoding = [Console]::OutputEncoding
[Console]::OutputEncoding = [Text.Encoding]::UTF8
try {
    & $javac -encoding UTF-8 -d $out -cp $jar $sources
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    # Keep this an array even when it holds a single element: splatting a bare
    # string would enumerate its characters in Windows PowerShell 5.1.
    $targets = @()
    if ($args.Count -eq 0) {
        $targets += 'examples\scripts'
    } else {
        foreach ($arg in $args) { $targets += $arg }
    }

    & $java '-Dstdout.encoding=UTF-8' '-Dstderr.encoding=UTF-8' -cp "$out;$jar" `
        com.uniyaml.cli.LintMain @targets
    exit $LASTEXITCODE
}
finally {
    [Console]::OutputEncoding = $previousEncoding
}
