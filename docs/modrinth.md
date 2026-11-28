# Publishing to Modrinth

This page covers the checklist and the automation used to publish UniYAML on
[Modrinth](https://modrinth.com/). Nothing here runs until the project and the token
exist.

## 1. One-time project setup

1. Create a Modrinth account and a project of type **Mod**.
2. Fill in the project page:
   - **Source** and **Issues** links: `https://github.com/xblnb/uniyaml` and
     `https://github.com/xblnb/uniyaml/issues`
   - **License**: MIT
   - **Supported loaders**: NeoForge, Fabric, Forge
   - **Game versions**: 1.21.1
   - **Summary**: `Edit recipes, datapacks, and configuration files with YAML and modern Language Server.`
   - **Icon**: `docs/logo.png`
   - **Gallery**: the screenshots in `docs/screenshots/`
3. Copy the project ID (or keep the slug) — it is the `MODRINTH_PROJECT_ID` value.
4. Create a personal access token at **Settings → PATs** with these scopes:
   - `VERSION_CREATE`
   - `VERSION_READ` (useful for checking existing versions)
5. Add repository secrets (**Settings → Secrets and variables → Actions**):
   - `MODRINTH_TOKEN` — the token
   - `MODRINTH_PROJECT_ID` — the project ID or slug
   - optional `MODRINTH_FABRIC_API_ID` — Fabric API project ID; defaults to the
     well-known `P7dR8mSH`

## 2. What the automation does

`.github/workflows/modrinth.yml` runs when a GitHub release is published (or manually
through **Run workflow**):

1. downloads the three jars attached to that release;
2. calls `tools/modrinth.ps1`, which creates **one version per loader**:
   - `UniYAML <version> (neoforge)` → `loaders: ["neoforge"]`
   - `UniYAML <version> (fabric)` → `loaders: ["fabric"]`, requires Fabric API
   - `UniYAML <version> (forge)` → `loaders: ["forge"]`
3. every version uses `game_versions: ["1.21.1"]`, `version_type` from the workflow
   input (default `release`), `environment: client_and_server` and `status: listed`.

If Modrinth rejects a duplicate version number, re-run the workflow with
**per_loader_suffix** enabled: version numbers become `21.1.1-dev-1+neoforge`,
`+fabric`, `+forge`.

## 3. Manual upload

```powershell
$env:MODRINTH_TOKEN = '<token>'

# preview the payload, upload nothing
.\tools\modrinth.ps1 -ProjectId uniyaml -DryRun

# upload the three jars from release\uniyaml-<version>-mc1.21.1\
.\tools\modrinth.ps1 -ProjectId uniyaml

# beta channel, custom changelog
.\tools\modrinth.ps1 -ProjectId uniyaml -Channel beta -Changelog "First public beta."
```

The script reads the version from `gradle.properties` unless `-Version` is given, and
looks for the jars in `release/uniyaml-<version>-mc<gameVersion>/` unless
`-ReleaseDir` is given.

## 4. Release checklist

1. Bump `mod_version` in `gradle.properties` (and `fabric`/`forge` if changed).
2. `./tools/release.ps1` builds all three jars and writes `release/<version>-mc1.21.1/`.
3. Commit, tag `v<version>`, push the tag; the release workflow builds and publishes
   the GitHub release with only the three jars.
4. The Modrinth workflow then uploads the same jars.
5. Check the project page: three versions, correct loaders, Fabric API dependency on
   the Fabric version.

## 5. Version numbers

The current scheme is `<MC major>.<MC minor>.<patch>[-suffix]`:

- `21.1.1-dev-1` — Minecraft 1.21.x, development build 1
- `20.1.0` — Minecraft 1.20.1 (planned)

Modrinth shows this string as the version number, so drop the `-dev-N` suffix for a
fully stable release if you prefer a clean `21.1.1`.
