# Offline lint for UniYAML scripts. No Minecraft, no Gradle needed.
# Usage:
#   .\tools\lint.ps1                     lint the example corpus (18 pass + 3 negatives)
#   .\tools\lint.ps1 <path> [<path>...]  lint specific files/dirs, exit 1 on any error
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
    foreach ($arg in $args) { $targets += $arg }

    if ($targets.Count -gt 0) {
        & $java '-Dstdout.encoding=UTF-8' '-Dstderr.encoding=UTF-8' -cp "$out;$jar" `
            com.uniyaml.cli.LintMain @targets
        exit $LASTEXITCODE
    }

    # Default corpus mode. Three files in examples\scripts are wrong on purpose
    # (UY001 directive typo, unclosed flow sequence, wrong field types): they exist so
    # the diagnostic wording can be reviewed, and the docs quote the 18/21 split.
    # Linting them together with the rest made the corpus exit 1, which turned the CI
    # gate red for a healthy tree. So: the positive scripts must pass, and every
    # negative demo must still be rejected - a silent pass there means we lost the
    # diagnostics the file demonstrates.
    $corpus = Join-Path $root 'examples\scripts'
    $knownBroken = @('broken.yaml', 'syntax.yaml', 'types.yaml')

    $positive = @(Get-ChildItem $corpus -Filter *.yaml -ErrorAction SilentlyContinue |
        Where-Object { $knownBroken -notcontains $_.Name } |
        ForEach-Object { $_.FullName })
    & $java '-Dstdout.encoding=UTF-8' '-Dstderr.encoding=UTF-8' -cp "$out;$jar" `
        com.uniyaml.cli.LintMain @positive
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

    foreach ($name in $knownBroken) {
        $file = Join-Path $corpus $name
        if (-not (Test-Path $file)) {
            Write-Host "lint corpus: missing negative demo $name"
            exit 1
        }
        $null = & $java '-Dstdout.encoding=UTF-8' '-Dstderr.encoding=UTF-8' -cp "$out;$jar" `
            com.uniyaml.cli.LintMain $file 2>&1
        if ($LASTEXITCODE -eq 0) {
            Write-Host "lint corpus: $name must fail but passed"
            exit 1
        }
        Write-Host "lint corpus: $name rejected as expected"
    }
    Write-Host 'lint corpus: OK'
    exit 0
}
finally {
    [Console]::OutputEncoding = $previousEncoding
}
