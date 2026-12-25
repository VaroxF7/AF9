# Novigen Sulfur Caves

Janne (2026-12-25): "port the sulfur caves into our mod, and improve them to make it fit our worldgen idea". The original is the Sulfur Caves biome of Minecraft 26.2 (Chaos Cubed),
which does not exist for 1.20.1. Everything here is written and drawn for Novigen from the public description of the biome (minecraft.wiki: Sulfur Caves, Potent Sulfur, Sulfur Cube,
Sulfur Spring, Sulfur Spike). No code, texture, model, structure or sound file of Mojang's newer versions is in it.

## What is different from Minecraft's

| Minecraft 26.2 | Novigen |
|---|---|
| Biome placed by climate noise | only over hot rock: the noise that also places the volcanic caves, a little more of it under warm land, never under icy land. About 6.7 % of the caves (lush caves: 9.1 %) |
| Sulfur and cinnabar replace the stone in noise blobs | tilted beds, each one material, with natural rock between them: sulfur, rock, cinnabar, rock, about 26 blocks in all |
| Small pools as features | big closed caverns with terraces of pools that hold each other up, like Pamukkale and the Dallol springs |
| Sulfur springs on the surface at random | a spring lies over the cavern that feeds it, so it shows where to dig |
| Sulfur spikes | formations, slabs, walls and stalactites of sulfur and cinnabar from Novigen's own cave formations |
| - | sulfur crystals, blue sulfur flames (as in the Ijen crater), pale yellow cave light and a thin haze |

## Where

`NovigenBiomeSource.inSulfurCaves` (biome `novigen:sulfur_caves`). It goes after the ice, sand and volcanic caves and before lush and dripstone caves. The big caverns
(`NovigenSulfurCaverns`, `NovigenSulfurSystem`) lie on their own grid of 240 blocks: one for about 650 x 650 blocks of land. They are never inside a glacier cave or a vibrant cavern, and
at least 42 blocks of rock lie over them, so the far terrain does not change. Measured by `NovigenSulfurCavernsTest` over 1728 cells: 234 caverns, 68 with a spring, no pool that spills,
90 % of the floor can be walked.

## Springs and the far terrain

`NovigenSulfurCaverns.springs` places the springs for real chunks and for SeedGen's chunks by the same rule. It asks only the seed and the ground, so both agree. No spring is
placed on special coasts, on steep ground, in water or on a piece of a structure.

## Blocks

`sulfur` and `cinnabar`, each raw, polished, bricks and chiseled, with stairs, slabs and walls, by hand or in the stonecutter. `sulfur_crystal`, `small_sulfur_crystal`, `sulfur_shards`
(light 6, 4, 2), `blue_flame` (light 9), growing sulfur spikes, and `potent_sulfur`:

- Under one to four blocks of still water it bubbles. The gas makes players who swim within three blocks dizzy.
- With magma under it, it is a geyser: a rest of 15 to 60 seconds, then a jet that lifts whatever is in it. Deeper water rests longer and throws higher. On lava it never rests.

## Sulfur Cube (`SulfurCube`)

A peaceful, slime-like animal of the sulfur caves. It swallows a full block (from the hand or from the floor) and becomes a ball that rolls when it is hit. How it flies depends on the
block: wood bounces, wool floats up and lands softly, ice slides, honey sticks, metal is heavy. TNT can be lit inside it, magma burns what it touches, blue ice freezes water. Shears
take the block out, a bucket picks the cube up with its block. Slimeballs make small ones grow. A grown one splits in two when it dies.

## Settings

`generateSulfurCaves`, `generateSulfurSprings` (new chunks), `sulfurCaveLight`, `sulfurCaveFog` (client). The first needs `generateCaveBiomes`. A shader pack replaces light and haze.

## Files

Textures: `python3 tools/sulfur_cave_textures.py`. Models, recipes, tags and names: `python3 tools/gen_sulfur_cave_assets.py` and `python3 tools/gen_formation_assets.py`.
Not in the game on purpose: a macerator recipe that turns the blocks into GregTech's sulfur and cinnabar dust.
