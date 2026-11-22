# UniYAML contract format specification v1

> Status: Draft 1. The goal is that **any tool** (not only UniYAML itself) can
> produce, validate, merge and edit contract files.

## 1. Why a standard instead of an internal format

UniYAML's extension point is not a Java plugin API but **shareable JSON contract
files**: pack authors, server owners and tool authors can edit them, merge them and
ship them inside a modpack. That enables three things a KubeJS bridge cannot:

- no code and no recompilation;
- contracts can be reviewed, diffed and version-controlled;
- one contract can be consumed by several tools (IDE completion, CI validation,
  server preflight).

Once you accept that, the format **must** have a public version policy and
compatibility rules; otherwise third-party files conflict and the ecosystem degrades
into "one private format per tool".

## 2. Versioning and compatibility

A file declares its format version with `schema`:

```json
"schema": "uniyaml/contracts@1"
```

- `@1` is the **major version**. Within a major version, backwards compatibility is
  guaranteed:
  - new versions may **add** optional fields and new `kind` values;
  - existing field names, enum values and merge semantics **do not change**;
  - readers must **ignore** unknown `x-` extension keys, and may reject unknown
    standard keys (see section 4).
- Breaking changes (renamed field, changed semantics, removed enum value) require
  `@2` and at least one major version of transition.
- A file may carry free text such as `"revision": "1.3"`; it is for humans and takes
  no part in any decision.

## 2.1 Two formats: JSON is canonical, YAML is author input

| Role | Format | Extension |
| --- | --- | --- |
| Canonical / distribution / cache / conformance tests | **JSON** (canonical form with sorted keys) | `.json` |
| Human editing (local fixes, pinning fields, comments) | YAML | `.yaml` |

Reasons:

- **Implicit types**: YAML parses `1.21` as a float and `yes` as a boolean. Contracts
  are full of version numbers, so this trap will be hit;
- **Canonical form**: JSON has a deterministic sorted form, which enables stable
  hashing and signatures; YAML does not;
- **Untrusted input**: YAML anchors/aliases add semantics (especially on top of our
  own merge rules); JSON does not;
- **Tooling**: registries, package indexes and HTTP APIs are JSON by default.

Readers **must accept both** inputs (YAML is a JSON superset) but only **produce**
canonical JSON:

```
yaml/json input -> parse -> structural validation -> canonical JSON output
```

The reference implementation provides normalization:

```
uniyaml --normalize contracts.yaml            # print canonical JSON
uniyaml --normalize contracts.yaml --out c.json
```

Requirement: version fields (`minecraft`, `loaderVersion`, values in `modVersions`)
**must be strings**; a value that parses as a number or date must raise an error that
asks for quotes. Silent conversion is not allowed.

## 3. File structure

```json
{
  "schema": "uniyaml/contracts@1",
  "minecraft": "1.21.1",
  "loader": "neoforge",
  "loaderVersion": "21.1.251",
  "modVersions": { "create": "6.0.4" },
  "tier": "community",
  "contracts": [
    {
      "id": "create:crushing",
      "kind": "recipe_type",
      "mod": "create",
      "fields": [
        { "name": "ingredients", "shape": "array", "required": true, "confidence": 0.95 },
        { "name": "processing_time", "shape": "number", "required": false,
          "confidence": 1.0, "pinned": true }
      ]
    }
  ]
}
```

| Field | Required | Meaning |
| --- | --- | --- |
| `schema` | yes | fixed prefix `uniyaml/contracts@` plus the major version |
| `minecraft` | yes | exact version; ranges are not accepted |
| `loader` | yes | `neoforge` / `fabric` / `forge` |
| `loaderVersion` | no | empty or absent means unrestricted; when present it must match exactly |
| `modVersions` | no | mod -> exact version; used to decide whether a contract is stale |
| `tier` | no | defaults to `auto`; see section 5 |
| `contracts` | yes | array of contract entries |
| `x-*` | no | vendor extensions; readers must ignore them |

Contract entry:

| Field | Required | Meaning |
| --- | --- | --- |
| `id` | yes | globally unique, `namespace:path` form |
| `kind` | no | defaults to `recipe_type`; extensible |
| `mod` | no | owning mod; empty means vanilla or not applicable |
| `fields` | yes | field array; duplicate names are not allowed |

Field:

| Field | Required | Meaning |
| --- | --- | --- |
| `name` | yes | field name |
| `shape` | yes | `string` / `number` / `boolean` / `array` / `object` |
| `required` | no | defaults to `false` |
| `confidence` | no | 0–1, default 0.5; breaks ties between equal tiers |
| `pinned` | no | pinned by a human; lower tiers may not override it |

## 4. Extension namespace

Keys prefixed with `x-` are allowed at any level and readers must **ignore them as
is** (never reject a file for an unknown `x-` key). Vendors can carry private data:

```json
"x-tool": { "name": "uniyaml-miner", "version": "0.2.0", "run": "2026-11-14T12:00:00Z" }
```

Conversely, **unknown non-`x-` standard keys must be rejected** — this is what keeps
the format from silently splitting.

## 5. Trust tiers

| tier | Meaning | May produce error-level validation |
| --- | --- | --- |
| `auto` | tool probing / static analysis | no, warnings only |
| `community` | shared community contract pack | yes |
| `official` | official contracts shipped with a mod/pack | yes |
| `local` | local hand-written fix | yes (highest priority) |

Priority: `local > official > community > auto`.

## 6. Merge algorithm (normative)

Steps are executed in order; implementations must match:

1. **Version binding**: `minecraft` or `loader` differ from the runtime -> reject the
   whole file; both `loaderVersion` values present and different -> reject.
2. **Staleness**: a mod in `modVersions` whose version differs from the runtime -> the
   whole file **is not merged** and is listed under `stale`.
3. **Per-field choice**: for equal names, take the first by `(tier, confidence)`
   descending.
4. **Conflicts**:
   - the winner differs from any candidate in `shape` or `required` -> record a conflict;
   - the winner's tier is **higher** than the loser's (or the winner is `pinned`) ->
     the conflict is "resolved by trust";
   - equal tiers -> the field is marked `disputed` and its contract **loses the right
     to produce errors** (downgraded to warnings).
5. **Contract tier**: the maximum tier among winning fields.
6. **Authority**: `tier != auto` with no `disputed` field -> may produce errors;
   otherwise warnings only.

## 7. Canonical output (for tools and tests)

Cross-tool comparison needs a deterministic serialization:

```json
{
  "schema": "uniyaml/contracts@1",
  "environment": { "minecraft": "...", "loader": "...", "loaderVersion": "...", "modVersions": { } },
  "contracts": [
    { "id": "...", "kind": "...", "tier": "local", "authoritative": true,
      "fields": [ { "name": "...", "shape": "...", "required": true, "tier": "...", "disputed": false } ] }
  ],
  "conflicts": [ { "contractId": "...", "field": "...", "winner": "LOCAL", "loser": "AUTO", "resolvedByTrust": true } ],
  "rejected": [ { "file": "...", "reason": "..." } ],
  "stale": [ { "file": "...", "reason": "..." } ]
}
```

- `contracts` sorted by `id`, `fields` sorted by `name`;
- numbers are JSON numbers, booleans are true/false;
- indentation and whitespace take no part in comparison (normalize semantically first).

## 8. Conformance levels

| Level | Requirement |
| --- | --- |
| **L1 read** | parse, validate structure, apply version binding and merging, emit the canonical form |
| **L2 produce** | generate contracts (probing/static analysis) with `x-tool` provenance |
| **L3 edit** | modify contracts safely, preserve `pinned` semantics, produce reviewable diffs |

When claiming compatibility, state the level and major version, e.g.
`UniYAML 0.1 (L3, contracts@1)`.

Conformance cases live in `spec/conformance/`; each directory holds
`environment.json` + `input/*.json` + `expected.json` (canonical output). Comparison
must be **semantic** (object key order is irrelevant); passing every case lets an
implementation claim the level.

## 9. Change process

- every format change goes through an RFC committed as `docs/rfc/NNNN-title.md`;
- within a major version only "new optional field / new kind / new tier" is allowed;
- deprecated fields must survive at least one major version and be marked
  `@deprecated since @1.x` in the spec;
- the conformance cases (`spec/conformance/`) are part of the spec: changing semantics
  requires updating them in the same change.

## 10. Security

- contract files are **pure data**; readers must not execute code, reflect or load
  classes based on them;
- readers should cap file size and contract count;
- a file without `tier` is treated as `auto`, so by default it **cannot produce
  errors**;
- do not trust `pinned`: it only affects merge priority, it is not a signature and does
  not make a source trustworthy.
