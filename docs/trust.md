# How much you can trust contracts and templates

"Generated templates are always correct" is not a promise we can keep: any
system that infers structure can have blind spots. What we can do is make a
mistake **discoverable, isolated and hidden by default**, and let the game itself
be the judge.

## Four layers

1. **Probing is measurement.** Contract fields come from a real recipe codec
   accepting or rejecting documents, not from guessing JSON shapes.
2. **An example is proof.** The minimal document the codec accepted is stored as
   `x-example` and marked `x-verified: true`; templates are generated from that
   example instead of being written from scratch.
3. **Fail closed.** Types without `x-example` get no template (measured on a
   50-mod setup: 203 of 211 types verified, 8 hidden). Their completion detail
   says "verified example".
4. **Regression corpus.** `examples/parity` plus a 50-mod startup test; every
   change is run against a real server.

## Remaining risks

- Handwritten templates (Create crushing and friends) are maintained by hand and
  are outside the codec verification chain;
- values inside an example come from probe candidates (e.g. `minecraft:stone`)
  and may not be what you want semantically, but they always parse;
- a mod update can make snapshots stale; restart the server to refresh
  `contracts/` and `universe.json`.

## Code rules for new contributions

- **No unnecessary mixins.** NeoForge no longer ships an empty mixin config;
  Fabric keeps only `MultiPackResourceManagerMixin` (without it the script pack
  cannot enter the resource stack).
- **Do not fight over event priority.** No `priority`/`receiveCanceled`; subscribe
  only to the startup/reload events you need.
- **No heavy work per tick or per keystroke.** Large files (`universe`,
  `recipes`) load lazily by mtime; completion lists are capped; no unbounded
  caches.
- **No meaningless try/catch.** Swallowing an exception requires saying what
  degrades; prefer narrow exceptions with an explicit fallback over
  `catch (Exception ignored)`.
- **Do not mutate vanilla or other mods.** Only write your own datapack files and
  the config directory.
