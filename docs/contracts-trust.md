# Contract trust: the codec passed, so why is a field missing?

## Conclusion

The codec did not lie, and `processing_time` is not unprobeable.

`auto-create-crushing.json` really did contain:

- `processing_time`
- `results[].count`
- `results[].chance`
- `x-example`

The problem was the **startup order**:

1. the initial resource reload triggers `ScriptReloadListener` first;
2. scripts are validated against **the previous run's contracts**, producing `UY038` /
   `UY048`;
3. only after `ServerStartedEvent` does `ContractProbeRunner` write fresh contracts;
4. if scripts are not loaded again, the editor and the log keep the old conclusion.

So "the codec accepted it" and "the contract misses a field" can both be true:
**probing wrote a new contract, validation used the old one.**

## Fixed

- `ContractProbeRunner` now reports whether contracts were refreshed;
- `ServerStartedEvent` **probes first, then loads scripts**;
- if scripts were already loaded, a successful probe forces one more load, so the new
  contracts are what ends up in effect;
- contracts gained `x-observed-fields`, recording the fields the probe actually saw in
  real recipes. You can now compare `fields` with `x-observed-fields` and spot fields
  that were observed but not recorded.

Commit: `e2efcf8`.

## Why other mods hit it too

This is a **systemic** problem, not a Create special case:

| Cause | Cross-mod? | Note |
| --- | --- | --- |
| startup order / stale contracts | yes | affects every type; fixed |
| candidate fields come from real samples | yes | a field that never appears in a loaded recipe cannot be guessed |
| codecs are lenient about unknown fields | some mods | a lenient codec makes the probe treat a candidate as "accepted" |
| nested / conditional fields | some mods | only top-level keys and observed array element keys are probed; deep structure may be incomplete |
| samples are filtered | yes | our own `uniyaml` namespace is skipped; conditional and generated recipes may not be in the sample |
| editor cache | yes | after the server writes contracts, the LSP must reload by mtime |

## What the trust model should say

`x-verified: true` currently means only this:

> the codec accepted one probe sample.

It does **not** mean "this is the complete schema".

A more accurate description:

- `fields`: fields the probe confirmed to exist;
- `x-observed-fields`: fields observed in real recipes;
- `x-element-keys`: keys observed on array elements;
- `x-notes`: why the probe gave up;
- `x-verified`: the sample passed the codec.

Therefore:

- contracts are good for **completion, field-name checks and required-field checks**;
- "not in the contract" must not be read as "the game will reject it";
- `UY038` (unknown field ignored) must stay a **warning**, never an error;
- types without `x-verified`, or with non-empty `x-notes`, need a lower severity.

## Implemented: contract tiers now really apply

The rules above used to be documentation only; they are now in code:

| Location | Behaviour |
| --- | --- |
| `ContractLibrary.Entry.reliable()` | a `tier=auto` contract only counts when `x-verified: true` **and** `x-notes` is empty; hand-written `local` / `official` / `community` contracts count as is |
| `RecipeValidator` | unreliable contracts are completion-only: no `UY038` (unknown field), `UY048` (disallowed element key) or `UY039` (shape mismatch); fields pass through |
| `ContractLibrary.Entry.coverage()` | "contract 4 fields (real samples observed 5) - unverified" |
| LSP hover / completion list | the type card shows coverage; unverified types get a warning marker and the probe's note, and observed-but-unrecorded fields are listed |
| `--contracts-report` | pre-release/CI checkpoint: reliable/unreliable counts plus the unrecorded-field list; exits 1 only when a **verified** contract is missing fields (which means the probe contradicted itself) |

Measured (`runs/server`, 63 mods, 216 contracts):

```
reliable 203 / unreliable 13; 9 types have unrecorded fields (0 of them verified)
  [unreliable] create:pressing    contract 2 fields (real samples observed 4) - unverified
  [unrecorded] mekanism:sawing    unreliable contract, observed: main_output, secondary_chance, secondary_output
```

`create:pressing` is the typical "probe gave up halfway" case: it stopped when it could
not find a valid value for `tag`, so `processing_time` never entered `fields`. Such a
contract now **does not** report `UY038` for `processing_time` nor `UY048` for
`results[].count`; the same document with a misspelled field under
`create:crushing` (a verified contract) still reports both. The tier decision is
per type, not a global switch-off.

`neoforge:conditions` and `type` do not count as unrecorded: the former is a loader
condition wrapper that is passed through by design.

## Status of the four follow-ups

1. **Clean first-launch verification (done)**: a real 63-mod server start shows no
   `UY038` / `UY048` in the first script load; the offline equivalent is
   `.\tools\lint.ps1 --contracts-dir runs\server\config\uniyaml\contracts <scripts>` -> 0
   warnings.
2. **Pre-release self-check (partly done)**: `--contracts-report` catches regressions
   such as missing fields or unreliable contracts; codec re-verification still means
   re-running `/uniyaml probe all` (the probe only writes `x-verified: true` when a
   sample was accepted, so re-running is the verification).
3. **LSP refresh (done)**: the contracts directory signature is now
   "directory + file count + newest mtime", so overwriting existing files is detected;
   the client watches `config/uniyaml/**` and sends
   `workspace/didChangeWatchedFiles`; the server reloads snapshots and re-diagnoses the
   whole workspace. Regression: `node tools/lsp-refresh-check.js` (including the
   "rewrite in place without changing the directory mtime" case).
4. **Coverage UI (done)**: hover, completion list and report all show
   "contract N fields (observed M)".

## In one sentence

**The root cause was "the old contract was used before the new probe ran", not an
untrustworthy codec.** But "the codec accepted a sample" only proves the sample is
valid, not that the schema is complete; contracts must state their coverage, or they
create a trust crisis.

## Plan B: pre-generate during development (current approach)

Contract generation is no longer part of server startup.

### Generating

1. start the server;
2. run in the console:

   ```text
   /uniyaml probe all
   ```

3. the probe writes `config/uniyaml/contracts/auto-*.json`;
4. the command reloads scripts internally;
5. stop the server;
6. ship `contracts/` as a release artifact.

### Startup

- **no automatic probing** at startup;
- only existing contracts are loaded;
- with no contracts the library is lenient, so "no contract" never produces field
  errors;
- to update contracts, run `/uniyaml probe all` explicitly.

### Why this is steadier

- no race of "old contract -> new probe -> reload again";
- contracts are a **build artifact**, not a runtime side effect;
- it matches ProbeJS's explicit `/probejs` dump;
- CI can check that contracts were regenerated for a new mod version.

### Verification commands

```text
/uniyaml probe all
/uniyaml reload
/uniyaml errors
```

`/uniyaml errors` should no longer contain `UY038` / `UY048` unless a contract is
genuinely stale.
