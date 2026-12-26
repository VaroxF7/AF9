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

## Oceans and the Arctic
Everything here works through the mod's own settings and biome tags.

- **River mouths.** Streams may end in `#minecraft:is_river` and `#minecraft:is_ocean`. Breakaway Ocean and Arctic Serene are in `#minecraft:is_ocean`, so streams and the currents
  of rivers run into them like into every other sea. The first 60 blocks of every sea floor are as shallow as before, so the mouths and their deltas do not change.
- **Plants on the sea floor.** `underwaterFlora=3` puts seagrass on the floor of all water, also in the oceans. They have plants of their own now, so
  `underwaterFloraBiomeBlacklist=#minecraft:is_ocean`. Rivers, lakes and streams keep theirs.
- **The ice cap.** `novigen:the_arctic` is in `streamBiomeBlacklist`: no stream starts on the ice. Meltwater streams start on the tundra around it and freeze over, like the rivers there.
- `allWaterBanks` stays at 1 (not 2), so the mod does not lay its bank materials over Novigen's beaches.

`tools/set-mod-settings.ps1` sets the lines, each only while it still has the mod's default or a value the script set before; `tools/sync-instance.ps1` runs it. The stream settings apply to new worlds.

## The carved rivers
- **Mouths.** The mod knows a river by its biome (`outletBiomes`: a stream may end in `#minecraft:is_river`). Novigen's rivers are the river biome from the first water to the sea, also
  through beaches, mangroves, stony shores and between the skerries of the Rocky Ridges (`NovigenRiversTest.riversAreTheRiverBiomeDownToTheSea`). Those coasts used to come first, so about a
  quarter of the river water was "beach" or "coast": no stream could end there.
- **Not covered:** a river in an open gorge through a mountain (1 to 4% of the open river water) and the rivers inside mountains keep the biome of the mountain.
- **Currents** (`flowVanillaRivers`) come from the mod, nothing in Novigen steers them.

## Hot springs and the Acidic Plain
Their lakes have shores and beds of their own, so for `novigen:hot_springs` and `novigen:acidic_plain`:
- no stream starts and no lake of the mod forms (`streamBiomeBlacklist`; the tag `#streamsreflowing:no_streams` says the same for version 3). A stream from elsewhere can still run through;
- no seagrass on the beds (tag `#streamsreflowing:no_underwater_flora`);
- no bank blocks on the shores (`data/novigen/streamsreflowing/bank_style/springs.json`, and `hydraulic_bank/springs.json` for version 3).

## Version 3 (beta since 2026-12-24)
3.0.0-pre218 has a Forge 1.20.1 jar. Guides: https://github.com/nice-john/SR-Public. New for us: a public API that lets Novigen read stream courses, lakes and heights; hydraulic banks; streams of
another fluid per biome. Calls that change what generates (own height source, own currents, continents) need a jar signed by the author until the beta ends; ask in an issue there.
Settings move to `config/reflowing.properties`. A world keeps the stream settings and the bank model it was made with.
