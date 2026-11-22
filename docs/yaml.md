# YAML dialect: YAML 1.2 core

UniYAML parses scripts with the **YAML 1.2 core schema**. It is not a js-yaml
runtime, but scalar semantics match js-yaml's defaults, avoiding YAML 1.1
surprises such as implicit booleans and octal numbers.

## Scalar rules

| Written as | Result | Note |
| --- | --- | --- |
| `true` / `false` | boolean | only true/false and their case variants |
| `yes` / `no` / `on` / `off` | string | no longer treated as booleans |
| `012` | number 12 | decimal, not octal |
| `0o12` | number 10 | octal requires the `0o` prefix |
| `0x10` | number 16 | hexadecimal |
| `~` / `null` / empty | null | same as 1.2 core |
| `2024-01-01` | timestamp | keeps js-yaml's default timestamp behaviour |

## Structure

- anchors/aliases and the `<<` merge key are supported;
- duplicate keys still raise `UY008` and point at the repeated key;
- a UTF-8 BOM at the start of a file is stripped (Windows Notepad case).

## Why not js-yaml

js-yaml 4 needs an extra JS engine (Nashorn/GraalJS), gives no usable AST
positions (which would cost line/column precision in diagnostics) and parses
slower. Semantic alignment is done by SnakeYAML's YAML 1.2 resolver, with no JS
runtime added.

## Self-check

```powershell
.\gradlew.bat build --offline
.\tools\lint.ps1 --yaml12-check
```

Covers: `yes`/`on` as strings, `012` as decimal, `0o12`/`0x10`, booleans, merge
keys, duplicate keys.
