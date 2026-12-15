# Create: Astral, permission record

Create: Astral (Laskyyy/Create-Astral, https://github.com/Laskyyy/Create-Astral) is **All Rights Reserved** by default; its
`LICENSE.md` (copied verbatim as `Create-Astral-LICENSE.md`, retrieved 2026-12-15) sends enquiries about direct use of its
resources to the Astral team.

On 2026-12-15 the Astral team gave the AF9 owner (Janne) permission by Discord. The reply, relayed by Janne as a screenshot
(`create-astral-permission.png`), reads:

> You can use all assets from the modpack inside your own modpack, we want to see how you can make it even better! and make
> a good experience for your users.

This permission covers use **inside the AF9 modpack**. It is not a licence to redistribute Astral's assets on their own.
Keep the credit (below) and this record with every copied part.

## What was taken

| af9 file | Create: Astral source (`kubejs/data/astralrails/`) | Changes |
|---|---|---|
| `af9-core/.../data/af9/structures/moon_oil_lakes/oil_lake_*.nbt` | `structures/overworld/shimmer_lakes/shimmer_lake_*.nbt` | `kubejs:shimmer` -> `gtceu:oil`, Chipped blocks -> vanilla, moss -> moon sand, jigsaw pool names renamed; the depth piece is 32 blocks, not 48 |
| `.../worldgen/template_pool/moon_oil_lakes/*.json` | `worldgen/template_pool/shimmer_lakes/*.json` | renamed pools |
| `.../worldgen/processor_list/moon_oil_lakes/*.json` | `worldgen/processor_list/shimmer_lakes/*.json` | Chipped rules removed |
| `.../worldgen/structure/moon_oil_lake.json`, `structure_set/moon_oil_lakes.json` | `worldgen/configured_structure_feature/shimmer_lake.json`, `worldgen/structure_set/shimmer_lakes.json` | 1.20.1 format, Moon biomes, same spacing 20 / separation 15 |
