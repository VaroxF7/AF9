# GTNH 2.9.0 terrain-generation configs (reference)

Copied unmodified from the `config/` folder of a fresh **GT New Horizons 2.9.0** CurseForge
install (Minecraft 1.7.10, Forge 10.13.4.1614), paths relative to `config/` preserved.
These are the pack's shipped defaults, kept as reference for the rwg2 work. They are not used by AF9 itself.

Relevant mods in that pack: `rwg2-2.0.6`, `RWG-alpha-1.5.3`, `defaultworldgenerator-0.5.0`,
`BiomesOPlenty-2.1.0.2308`, `gregtech-5.09.54.265`. There is no separate RTG jar; the `RTG/` config folder
was present in the shipped config (rwg2 is the Realistic Terrain Generation port).

| File | What it is |
|---|---|
| `defaultworldgenerator.cfg` | Picks the default world type (`RWG2_CONTINENTS`), the whitelist (`flat`, `RWG`, `RWG2_CONTINENTS`) and the flat-world template |
| `rwg2.cfg` | RWG2 settings; biome ID assignments (rivers, oceans, ...) starting at 300 |
| `RWG.cfg` | Old Realistic World Gen Alpha settings; biome IDs starting at 200 |
| `RTG/rtg.cfg` | Global terrain settings (bedrock block and layers, and the other core options) |
| `RTG/biomes/*.cfg` | Per-biome terrain parameters, one file per biome source mod: vanilla, biomesoplenty, highlands, extrabiomes, enhancedbiomes, atg, abyssalcraft, thaumcraft and others. The large ones are vanilla, biomesoplenty and enhancedbiomes |
| `biomesoplenty/biomegen.cfg` | Which BOP biomes generate |
| `biomesoplenty/biomeweights.cfg` | BOP biome spawn weights |
| `biomesoplenty/ids.cfg` | BOP biome IDs |
| `biomesoplenty/terraingen.cfg` | BOP terrain generation options |
| `biomesoplenty/main.cfg`, `misc.cfg` | BOP general and misc options |
| `biomesoplenty/structures/strongholds.cfg`, `villages.cfg` | BOP stronghold and village generation |
| `GregTech/WorldGeneration.cfg` | GregTech world generation options (ores, not terrain) |

Not included: `ClimateControl/biomesoplentyInCC.cfg`, `ThaumcraftMobAspects/BiomesOPlenty.cfg`, and lang files.
