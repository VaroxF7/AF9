# Immersive Weathering in the pack

Mod: Immersive Weathering 2.0.5 (Forge 1.20.1) with Moonlight Lib 2.16.39. Both jars are already in the Noviux LOD Test instance.
Config: `immersive_weathering-common.toml` and `-client.toml` in the instance's `config/` folder (the mod writes them on first start; they are not in this repository; defaults read from the instance on 2026-11-17).

## Worldgen with Novigen
Immersive Weathering adds its features through Forge biome modifiers keyed on biome tags (`immersive_weathering:has_moss`, `has_loam`,
`has_ivy`, `has_lakebed`, `has_dune_grass`, `has_sandy_dirt`, `has_silt`, `has_permafrost`, plus the climate tags `icy`, `hot`, `wet`).
Those tags only list vanilla biomes (and a few Forge/c tags), so Biomes O' Plenty biomes got no weathering features. Novigen now ships
additive tag files (`replace: false`, every entry `required: false`) that add the matching BOP biomes, so Novigen terrain gets the same
moss, loam, ivy, lakebed, silt, permafrost and icy behaviour as vanilla biomes. SeedGen LODs run the same features as the real
chunks, so all of them are in the far terrain too (see [seedgen.md](seedgen.md)).
Novigen already resolves Immersive Weathering blocks by registry path (`NovigenColumns.iw`), falling back to vanilla when absent.
Its `moss` grows on the damp walls of the ordinary caves and vibrant caverns (`NovigenCaveLife`, `docs/novigen-rock-caves.md`).
The ice caves use its icicles, frost, permafrost and frosty plants ([novigen-ice-caverns.md](novigen-ice-caverns.md)).

The polar seas and the Arctic (`novigen:breakaway_ocean`, `arctic_serene`, `the_arctic`, `arctic_tundra`) are in the `icy` tag. Permafrost, frost, silt and frosty plants
are laid there by Novigen itself, in the patches where they belong ([novigen-oceans.md](novigen-oceans.md)), so these biomes are not in `has_permafrost` or `has_silt`.
The mod's thin ice only grows at night next to `minecraft:ice` and only turns into full ice beside packed ice, so it stays a rim round some floes and does not close the leads.

The Highland Savanna (`novigen:highland_savanna`) counts as a savanna, but gets no earthen clay and no sandy dirt: the scattered patches made its calm ground look
messy. `data/novigen/forge/biome_modifier/no_scattered_earth_highlands.json` removes the two features there ([novigen-highland-savanna.md](novigen-highland-savanna.md)).

## Tick cost
Weathering is data driven (`data/immersive_weathering/block_growths/*.json`, 78 files, plus `fluid_generators`). Each growth runs on random,
rain, clear-sky or lightning ticks of its owner blocks. The common config lists `block_growth_blacklist` to disable single growths by file
name (for example `weeds`, `weeds_spread`) without a datapack. Nothing is disabled yet: it has not been measured, and the pack rule is not
to cut features without evidence. To measure: `/spark profiler start --timeout 120` before and after, in a loaded base, and put the
heaviest growths into the blacklist.
Leaf piles come from `leaf_piles_from_leaves` (chance 0.0005 per leaf block tick); watch it with Dynamic Trees leaves in a big forest.

## GTCEu
Rusting and moss only affect blocks in the `rustable`, `mossable` and `crackable` tags (vanilla iron, stone and brick types and the mod's
own blocks). GregTech machines and casings are not in those tags and must not be added.

## To verify in game (needs the combined relaunch)
- BOP snowy, rainforest, woodland and marsh biomes show icicles, loam, ivy and silt.
- Dynamic Trees leaves make leaf piles (or not) without errors in `latest.log`.
- `/spark tps` before and after a few minutes in a forest.
