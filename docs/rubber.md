# Rubber without rubber trees

GT's rubber trees are gone from the pack. All latex now comes from farmable
plants, and the rest of the rubber chemistry is GT's own (it never needed trees).

Code: `af9-core/src/main/java/com/af9/core/recipes/gen/GenRubber.java` (the whole AF9 layer).

## 1. Rubber: solid and liquid (steam age on Create, 3 steps)

```
plant -> extractor, ULV (LV machine now; steam extractors are removed): 4x vine, 4x sugar cane, 4x kelp,
  16x any leaves, 2x any saplings, or 1x slime ball -> 1 sticky resin
  (Create way: the garden plants press as usual; resin itself comes from the farm)
sticky resin -> press (Create): 1 resin -> 3 raw rubber dust
  (or extractor, ULV: same yield; or centrifuge, LV: 1 resin -> 3 raw rubber + 100 mB glue + 15 % plant ball)
raw rubber + sulfur -> mixer, heated (Create): 3 raw + 1 sulfur -> 1 rubber ingot (solid)
  (or alloy smelter, ULV; or chemical reactor, LV: 9 raw + 1 sulfur -> 1,296 mB rubber fluid, the liquid rubber for cables)
```

The vulcanization recipes are GT's (`rubber_bar`, `rubber`, `rubber_sheet`):
kept as-is. Sulfur comes from mining, as before. Slime smelting to resin
in the furnace keeps working; the extractor slime recipe is just faster.

## 2. Silicone rubber (LV-MV, 4 steps, no oil)

GT's shortcut chain, unchanged (no trees ever in it):

```
salt + sulfuric acid -> hydrochloric acid (GT: sodium_bisulfate_from_salt)
carbon + oxygen -> carbon monoxide, + hydrogen -> methanol (GT: methanol_from_monoxide)
silicon + HCl + methanol -> polydimethylsiloxane (GT: polydimethylsiloxane_from_silicon)
9 polydimethylsiloxane + sulfur -> silicone fluid (GT: silicone_rubber)
```

Silicon comes from quartz as usual; chlorine from salt water or H2 + Cl2.

## 3. Styrene-butadiene rubber (late, needs asteroid oil)

Unchanged GT chain, documented here so the gating is clear:

```
ethylene + benzene -> styrene (GT: styrene_from_benzene)
oil cracking -> butane -> butene -> butadiene (electrolyzers, MV)
butadiene + styrene + air/oxygen -> raw SBR dust (GT: raw_sbr_from_air/oxygen)
9 raw SBR + sulfur -> SBR fluid (GT: styrene_butadiene_rubber)
```

AF9's oil lives in the Asteroid Field (`docs/oil.md`), so SBR stays the
space-age rubber. Nothing in it referenced trees.

## 4. What was removed

`rubber.js` removes every recipe that takes `gtceu:rubber_log`,
`rubber_wood`, `stripped_rubber_log`, `stripped_rubber_wood`,
`rubber_leaves` or `rubber_sapling` (plus the two separations by id).
Generic wood recipes that take any log or sapling by tag (charcoal, sticks)
are left alone: they make charcoal and sticks, not rubber.

Worldgen: rubber trees must stay disabled where the pack disables them
(GT configured feature `RUBBER`); with no trees in the world the loot resin
on natural logs never appears either.

## 6. Rubber trees in the world (Dynamic Trees)
GT's own `gtceu:rubber_tree` world feature is switched off (`novigen/.../data/gtceu/forge/biome_modifier/rubber_tree.json`, `forge:none`).
On 26.4 GregTech 8 has a second one for swamps (`gtceu:rubber_tree_swamp`); Terra switches off both (`ashfall-terrain/.../data/gtceu/neoforge/biome_modifier/`). The addon `rubberdt` has no 26.4 version in the pack yet, so 26.4 worlds have no rubber trees until it is ported.
The rubber tree is the Dynamic Trees addon **GregTech Rubber Tree for Dynamic Trees** (mod id `rubberdt`, MIT, by Restor, Modrinth `rubber-tree-for-dynamic-trees`,
needs Dynamic Trees and GTCEu): species `rubberdt:rubber` on GT's rubber log, leaves and sapling, 1 tree in 16 in the vanilla jungles.
`af9-core/src/main/resources/trees/af9/world_gen/default.json` adds it (only if the addon is loaded) to BOP rainforest, tropics and fungal jungle and to other
mods' `forge:is_jungle` biomes. Rubber trees stay jungle-only (Janne, 2026-12-25). AF9 once shipped its own species `af9:rubber` (PRs 457, 465); it was dropped
for the addon. The jar goes into the instance's mods folder by hand (it is not part of AF9 Core). **Patch needed:** its `META-INF/mods.toml` asks for `gtceu` `[1.6.4,)`, but AF9's GTCEu fork is versioned `0.0.x-beta`, so Forge refuses to start with it as shipped. Change that one `versionRange` to `[0.0.1-beta,)` inside the jar (MIT licence allows it; the patched copy keeps the file name).
