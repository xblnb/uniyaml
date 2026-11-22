# Coexisting with KubeJS: it owns behaviour, we own data

Short version: **we do not compete on behaviour; we make the data side something
KubeJS can call.**

KubeJS already does behaviour well (event callbacks, arbitrary Java calls, dynamic
registration logic), and our three-line constraint rules it out. Conversely, we have
things KubeJS cannot offer:

| Capability | KubeJS | UniYAML |
| --- | --- | --- |
| Runtime behaviour, arbitrary logic | yes | no |
| Registry snapshot (offline) | no | yes |
| Tag contents (expanded offline) | no, runtime only | yes, `tagItems()` |
| Recipe contracts (fields / nested shapes) | no | yes, `contractFields()` |
| Recipe graph (who produces / consumes) | no | yes, `recipesProducing()` |
| Compile-time line/column diagnostics | runtime errors only | yes |
| Removal impact preview | no | yes |

## Three ways to coexist

### 1. At the datapack layer (no code)

Our output is a standard datapack, so KubeJS events can act on it directly:

```js
// KubeJS can remove or modify recipes UniYAML generated
ServerEvents.recipes(event => {
    event.remove({ id: 'uniyaml:crush_gold' })
})
```

### 2. Through the Java API (KubeJS calling our data side)

```js
const Uni = Java.loadClass('com.uniyaml.api.UniYaml')

Uni.tagItems('c:ingots')                 // tag contents (offline snapshot)
Uni.recipesProducing('minecraft:torch')  // recipe ids producing it
Uni.contractFields('create:crushing')    // contract fields
Uni.isRequired('create:crushing', 'processing_time')
Uni.summary()                            // one-line summary for logging
```

Full example: [examples/kubejs/coexist.js](../examples/kubejs/coexist.js).

Everything is **read-only**: nothing is registered, changed or executed, so it
cannot break KubeJS's model and adds no new attack surface.

### 3. Complementary diagnostics

- KubeJS errors surface at runtime, often only once you are in game;
- UniYAML reports field, reference, topology and assertion problems **while you
  write**;
- install both: KubeJS decides *what happens*, UniYAML decides *whether the data is
  correct and what it affects*.

## Boundaries (stated plainly)

1. **Recipes KubeJS generates at runtime are invisible to us** (they are not in the
   datapack), so `recipes_patch` / `recipe_remove` only touch datapack recipes; handle
   dynamic recipes on the KubeJS side.
2. **Our recipes are visible to KubeJS** (the datapack loads first, KubeJS events run
   on top), so KubeJS can remove or modify them.
3. **No KubeJS event bridge**: we do not forward events to KubeJS and do not take
   over its scheduler.
4. **The API is read-only**: no `registerItem`-style writers, which would become a
   second registration system.

## Why this is the right split

- KubeJS 1.21+ no longer supports both Forge and Fabric, while our data side is
  loader-neutral by nature;
- pack authors really do split work into "data in YAML, behaviour in JS"; this keeps
  each side where it belongs;
- contracts, topology and assertions have no equivalent on the KubeJS side and
  should not be its job.
