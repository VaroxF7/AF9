# Streams Reflowing in the pack

Mod: [Streams Reflowing](https://modrinth.com/mod/streams-reflowing) 2.17.5 (Forge 1.20.1) by nice-john. All Rights Reserved. The pack
installs the unmodified jar as an ordinary mod; its code is not decompiled, patched or copied (its licence forbids that). Changes to its
code need the author (nice-john, https://github.com/nice-john/SR-Public/issues).

In SeedGen LODs: its streams, their plants and their snow are placed features that it adds to the biomes, and SeedGen runs every such feature in memory
(see [seedgen.md](seedgen.md)). Water that its flow moves later, in a loaded world, is not known from the seed.

What it does (from its page): streams that follow the terrain and pool into lakes, a directional flow for rivers towards the ocean, and water
that keeps flowing over source blocks, so drops become cascades. It works on top of any terrain generator, so it runs on Novigen terrain.

## Install
The pack is managed in CurseForge, so there is no mod list in this repo: add `StreamsReflowing-1.20.1-forge-2.17.5.jar` to the instance
`mods/` folder (and to the Noviux LOD Test pack).

## Water lag
Streams Reflowing's flowing water is heavy on server ticks. Only its own settings can reduce that (the page names them; the config file
holds the exact keys, written on first start):
- lower the quality preset (Potato to Max) in its worldgen/gameplay config;
- turn off its organic water flow ("flowing vanilla water") if TPS still dips;
- turn off the river drain flow if needed;
- pregenerate with Chunky first, so generation cost is paid once.

Measure with spark (`/spark tps`, `/spark profiler start --timeout 120`) before and after each change and record it here.
Nothing has been measured yet.
