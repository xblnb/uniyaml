# Composition: includes, variables, deep merging

All three features are handled by `ScriptResolver` before compilation, and the game,
the CLI and the LSP use the same path.

## 1. `!include` across files

```yaml
# main.yaml
recipes: !include ./fragments/recipes.yaml
```

```yaml
# the whole file is one fragment
!include ./database/prod.yaml
```

- paths are relative to the **current file**; `./`, `../` and absolute paths work;
- `.yaml` / `.yml` may be omitted;
- expansion is recursive, up to 32 levels;
- a cycle raises `UY111`, a missing file `UY110`;
- included content keeps the line and column positions from its own file, so errors still
  point at the file that is actually wrong.

## 2. Variable interpolation

```yaml
vars:
  metal: minecraft:iron_ingot
  amount: 3

recipes:
  uniyaml:metal_block:
    type: minecraft:crafting_shapeless
    ingredients: [minecraft:cobblestone]
    result:
      item: "${metal}"
      count: ${amount}
```

Supported:

| Form | Meaning |
| --- | --- |
| `${VAR}` | a variable |
| `${VAR:-fallback}` | default when undefined or empty |
| `{{ VAR }}` | same (template style) |
| `{{ VAR | default("fallback") }}` | template-style default |
| `$${VAR}` | escape: emits the literal `${VAR}` |
| `${env.HOME}` | environment variable (`env` is a built-in mapping) |
| `${file}` / `${dir}` | current file name / directory |

**Type preservation**: when the whole string is exactly one placeholder, the variable's
type is kept; embedded in a larger string it becomes text.

**Scope**: inherited variables < current file's `vars:` < built-in `file/dir/env`.
An include inherits the parent scope; a file's own `vars` only apply inside it.

Undefined without a default raises `UY113`; it never silently becomes an empty string.

### 2.1 Boundary with runtime templates (important)

`${...}` is resolved at two different times; do not mix them up:

| Form | Resolved by | When |
| --- | --- | --- |
| `${vars.x}` / `${pvar.x}` | the event layer (`Templates.render`) | in game, from saved data; unset counts as 0 |
| `${player.name}` and other event properties | the event layer | in game, from the current context |
| `${my_var}` | compile time (this section's scope) | while compiling; undefined = `UY113` |

Therefore:

- the whole `on:` subtree skips file-variable interpolation: `${...}` there belongs to
  runtime templates and is validated by `EventCompiler` against event definitions
  (`UY037`), so a wrong property name is reported precisely;
- the `vars.` / `pvar.` prefix is never judged "undefined" anywhere (same rule as a
  condition where `vars.x` defaults to 0);
- conversely, you cannot interpolate a file variable inside event text: put it under
  `vars:` and use `${vars.x}`, or expand it in a generator.

> This boundary has bitten before: the interpolation layer ran first, judged
> `${player.name}` as `UY113`, and the error disabled the whole script, so the events
> silently disappeared. The regression lives in the `--vars` self-check.

## 3. Deep merging (config inheritance)

```yaml
# base.yaml
vars:
  material: minecraft:stone
recipes:
  uniyaml:tool:
    type: minecraft:crafting_shapeless
    ingredients: [minecraft:cobblestone]
    result:
      item: ${material}
      count: 1
```

```yaml
# prod.yaml
extends: ./base.yaml
recipes:
  uniyaml:tool:
    result:
      count: 4
```

Result: `type`, `ingredients` and `result.item` come from the base; `result.count` is
overridden.

Rules:

- same key, both values mappings -> merge recursively;
- lists and scalars -> the later one wins;
- `extends` takes a path or a list of paths, merged in order;
- a missing base raises `UY110`, a cycle `UY114`.

## 4. Self-check

```powershell
.\tools\lint.ps1 --registry demo\instance\config\uniyaml\registry.json x-lint\resolve\child2.yaml
```

Real cases live in `x-lint/resolve/` (include, recursion, variables, defaults, deep
merge, cycles, missing files).
