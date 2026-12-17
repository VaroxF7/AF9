# Moon terrain (from TerraFirmaGreg's Moon)

Janne wanted the Moon to feel like the Moon of **TerraFirmaGreg Modern** (Modpack-Modern, LGPL-3.0, commit `63e5395`; licence text in
`licenses/TerraFirmaGreg-Core-Modern-LGPL-3.0.txt`, same licence). Copied and adapted (all data, no code):

| TFG file (`kubejs/data/...`) | Here | Change |
|---|---|---|
| `ad_astra/dimension/moon.json` biome list | `data/ad_astra/dimension/moon.json` | same 10 multi-noise climate points (continentalness x weirdness, humidity for plains/sands), ids `af9:moon/*`; generator is vanilla noise with `af9:moon` settings |
| `tfg/worldgen/biome/moon/*.json` | `data/af9/worldgen/biome/moon/*.json` | Ad Astra's own `lunar_wastelands` biome as base (sky, fog, carvers, ores, dripstone, mobs); TFG's own TFC/TFG-Core features, sounds and mobs left out |
| `noise/stone_layer_moon_1/2.json` | `af9/worldgen/noise/moon_stone_layer_1/2.json` | as is |
| `noise_settings/moon_noise.json` surface rule | `af9/worldgen/noise_settings/moon.json` | TFG's terrain functions equal Ad Astra's, so the shape comes from Ad Astra's own moon settings; the surface rule is TFG's 3x3 patches picked by two noises, with Ad Astra moon stone/deepslate/glacio stone and vanilla basalt, blackstone, andesite, diorite, tuff, smooth basalt in place of TFC rocks; Lunar Sands get moon sand |
| `placed/configured_feature/moon/crater/*` | `af9/worldgen/*_feature/moon/crater/*` | small, medium, large, extra large bowls (vanilla geodes of air) as is; the `tfc:if_then` meteorite block in the big ones is left out |
| dead coral features | `moon/dead_coral_*`, `moon/sand_dunes` | rebuilt with vanilla patches (TFG's coral types are TFG-Core features) |

## Kept working
- Every new biome is in `#af9:has_structure/moon_oil_lakes` (PR 361 oil lakes), AE2's `has_meteorites` (kubejs tag) and Ad Astra's moon dungeon / lunarian village tags.
- `ad_astra:lunar_wastelands` stays valid for old worlds, but is no longer placed in new chunks.

## Not done yet (needs TFG-Core blocks/mods)
Asurine and Certus fields, Chorus plants, Lightbloom flora, TFG moon rocks (hardened, gravel), geodes, veins, moonbase and rabbit-house structures, Moon rabbits, Species and Enderman Overhaul mobs, Moon sounds, meteorite stones in craters.

## Not tested in game
Written without a Minecraft run: check a new Moon chunk with `/locate biome af9:moon/lunar_sands`, surface colours and craters; also that existing Moon bases still stand (old chunks keep their biome).
