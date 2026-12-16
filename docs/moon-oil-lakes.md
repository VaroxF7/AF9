# Moon oil lakes

Oil lakes on the Moon, ported from **Create: Astral**'s Shimmer Lakes (credit and permission: `licenses/create-astral-permission.md`).
Each lake of shimmer there is a lake of `gtceu:oil` here: the Moon's oil source next to the asteroids' Oil Regolith (`docs/oil.md`).

## How it generates
- Structure `af9:moon_oil_lake` (jigsaw, `worldgen/structure/moon_oil_lake.json`), set `af9:moon_oil_lakes`, random spread
  spacing 20 / separation 15 chunks (about one per 300 blocks), step `underground_structures`.
- Biomes: tag `#af9:has_structure/moon_oil_lakes` = `ad_astra:lunar_wastelands` (the whole Moon).
- Pieces: `oil_lake_start` (a jigsaw on the surface) -> `oil_lake_depth` (a 32-block shaft of nothing) -> one of three
  21x15x21 caverns (`oil_lake_1..3`, oil 3 blocks deep at the bottom, blackstone/basalt/deepslate walls) with extra
  rooms from `moon_oil_lakes_lake_adds`. The cavern top lies about 33 blocks under the surface, its bottom about 48.
  Original Astral shaft: 48 blocks; shortened so the lake stays above the world floor on low ground.
- Oil is the placeable fluid block `gtceu:oil` (fork patch 0039, `docs/placeable-fluids.md`): bucket it out, or take it with a
  pump. A lake holds about 570 oil blocks.
- Changes from the original: Chipped blocks became vanilla deepslate / blackstone, moss became moon sand, and the amethyst, calcite and tuff became blackstone and basalt (an oil-stained cavern), so nothing needs a
  mod the pack does not have.

## Not checked
Not generated in a real Moon world yet: the surface height of the Moon, the lake's position and the look of the oil are
unverified. Test in a new Moon chunk (`/locate structure af9:moon_oil_lake`).
