# Which blocks the Noviux LOD builder drops or flattens (code audit, not game-tested)

Format limit: every block state is baked once into 6 face images (colour + depth). Each face becomes ONE flat quad, cropped to the bounding box of its drawn
pixels, at ONE depth (average for solid, minimum for cutout/translucent). Source: `ModelFactory.processTextureBakeResult`, `SoftwareModelTextureBakery`.

| # | Block kind | What happens | Proposed fix | Cost |
|---|-----------|--------------|--------------|------|
| 1 | Modded stairs (Forge supplier ctor) | `addEntry` read the vanilla `baseState` field, which Forge leaves on AIR for supplier-built stairs, so they became AIR: invisible. **Fixed in this PR** (reads `stateSupplier`, falls back to the stair's own model). | done | ~0 |
| 2 | Block-entity-rendered blocks (chests, signs, banners, beds, skulls, shulkers, most machines/pipes/cables) | Model has no quads (`TODO: support block model entities`, `BakedBlockEntityModel` is unused). Becomes a cube only if its shape is >=0.75 in every axis (auto fallback), otherwise invisible. | Bake a stand-in from the particle sprite for any non-invisible BER block with a non-empty shape, cropped to the real shape bounds instead of a cube. | Low, bake time only |
| 3 | Models that need `ModelData` / world context (connected textures, Framed blocks, GT pipes and cables, Create casings) | Baked with `ModelData.EMPTY`, so they show the default/unconnected model or come out empty. | Per-mod rules in `noviux-lod-compat.json` (already supported: remap / full_cube). Add defaults for GTCEu pipes/cables and Create. | Low |
| 4 | Stairs (all, vanilla too) | Deliberately a cube of the base block, so they look fatter than real. | Optional: bake the real stair model (6 face quads, top at average depth). More unique models. | Model table is 65536 entries; stairs add ~5 shapes x wood types. Medium |
| 5 | Slabs, carpets, trapdoors, pressure plates, snow layers | Baked from the real model, drawn as thinner quads. Top face is a plane at average depth, fine. Neighbour culling treats the face as not occluding when depth > 0.1, so no holes. | none needed | n/a |
| 6 | Fences, walls, panes, iron bars, ladders, vines | Baked per state. Each face is a bounding-box crop with alpha discard at one depth, so posts and rails are flattened into thin planes; thin parts (<1.5% coverage) vanish only when the block shape is also not nearly full (then dropped as empty model). | Raise `minCoverage` handling for non-full shapes: keep any quad that has >0 pixels. | Low |
| 7 | Doors, beds, plants with two halves, chests opened | Static default model only, state properties (open) respected, no animation. | none | n/a |
| 8 | Dynamic Trees branches | Already handled by pillar bake. | none | n/a |
| 9 | Translucent blocks over water (ice, stained glass) | Single layer only, some alpha pulled out by design (see ice code). | none | n/a |
| 10 | Non-shaded models (shade:false: leaves packs, plants, mod blocks) | Mipmap switch tied to shaded flag; fixed for leaves and fluids only (PR 168). Other `shade:false` models still sample mip 0 and shimmer. | Extend flag 32 to all cutout models. | Low, small LOD texture sampling change |

Not covered by this audit: terrain (SeedGen) mismatch, see project memory. Item 1 is the likely cause of the stairs Janne saw; verify in game by checking
that a modded stair (e.g. from a wood mod) appears in LOD, and read `noviux compat` lines in the log.
