# Texture credits

Some item textures are taken from **GT5-Unofficial** (GregTech: New Horizons),
<https://github.com/GTNewHorizons/GT5-Unofficial>, licensed under the GNU Lesser General Public License v3.0 or later.
That project credits Jimbno's UU-Tex pack and other texture artists for parts of its base pack.

| af9 texture (`af9-core/.../textures/item/`) | GT5-Unofficial source (`src/main/resources/assets/gregtech/textures/items/`) | Changes |
|---|---|---|
| `optical_cpu.png` (+ `.mcmeta`) | `gt.metaitem.03/726.png` (Optically Perfected CPU) | recoloured amber to dark prism glass (`tools/textures/optical_recolor.py`) |
| `optical_ram.png` (+ `.mcmeta`) | `gt.metaitem.03/725.png` (Optically Compatible Memory) | animated: a light pulse runs down it (`tools/textures/animate_optical.py`); recoloured amber to dark prism glass (`optical_recolor.py`) |
| `optical_fiber_cable.png` (+ `.mcmeta`) | `gt.circuitcomponent/processed/processedcableopticalfiber.png` (Split Optical Fiber Cable) | animated: a light pulse runs along it |

`nano_particles.png` (an orbiting swarm, `tools/textures/nano_particles.py`) and `fiber_interconnects.png` are our own work (`tools/textures/optical_items.py`, animated by `animate_optical.py`); neither is taken from GTNH.

## Industrial Cutting Machine

The Industrial Cutting Machine is a copy of GTNH's (GT5-Unofficial `MTEIndustrialCuttingMachine`, LGPL-3.0 or later,
<https://github.com/GTNewHorizons/GT5-Unofficial>; licence text in `licenses/GT5-Unofficial-LGPL-3.0.txt`). Its textures:

| af9 file | GT5-Unofficial source (`src/main/resources/assets/`) | Changes |
|---|---|---|
| `af9-core/.../textures/entity/cutter/cutter_t1..t4.png` (saw blade, four blur frames each) | `gregtech/textures/model/cutter_t1..t4.png` | none |
| `af9-core/.../textures/block/cutter_casing.png` (Cutting Factory Frame) | `gregtech/textures/blocks/iconsets/CUTTING_FACTORY_FRAME.png` | none |
| `af9-core/.../textures/block/cutter_casing_ctm.png` (+ `cutter_casing.png.mcmeta`) | — (our own sheet) | the connected texture: the frame stays only at the edge of a group of blocks, the plating runs on across them (`tools/textures/industrial_cutter.py`) |
| `kubejs/assets/gtceu/textures/block/multiblock/industrial_cutter/overlay_front*.png` (+ `.mcmeta`, controller face) | `miscutils/textures/blocks/iconsets/controllerFaces/industrialCuttingMachine{,Active,Glow,ActiveGlow}.png` | redrawn in the same spirit: a viewport with the saw and a readout, two cells and the lamp; idle, working (the saw turns, sparks fly) and paused, each with an emissive layer (`tools/textures/industrial_cutter.py`) |

The structure (9 x 4 x 3) and the blade's size, position, speed, spin-up and motion blur are taken from the original;
`SawBladeRender` is a port of its `renderTESR` to 1.20 (the GL clip plane under the floor is a hand-made polygon clip).
GTNH's sawblade items, tiers and recipe changes are not ported: the blade texture follows the energy hatch tier instead.

## Large / Extreme Combustion Engine (block textures)

The Large and Extreme Combustion Engines wear GTNH's look. Taken from GT5-Unofficial (LGPL-3.0 or later), unchanged unless noted,
into `kubejs/assets/gtceu/textures/block/` (they replace GTCEu's textures of the same name):

| af9 texture | GT5-Unofficial source (`textures/blocks/iconsets/`) | Changes |
|---|---|---|
| `casings/gearbox/machine_casing_gearbox_titanium.png` | `MACHINE_CASING_GEARBOX_TITANIUM.png` | none |
| `casings/pipe/machine_casing_engine_intake.png`, `..._extreme_engine_intake.png` | `MACHINE_CASING_ENGINE_INTAKE.png`, `MACHINE_CASING_EXTREME_ENGINE_INTAKE.png` | none |
| `casings/pipe/machine_casing_*engine_intake_active.png` (+ `.mcmeta`) | same | 4-frame animation, a brightness pulse |
| `multiblock/generator/large_combustion_engine/overlay_front*.png` | `OVERLAY_FRONT_DIESEL_ENGINE[_ACTIVE][_GLOW].png` | the paused face is the idle one; no animation |
| `multiblock/generator/extreme_combustion_engine/overlay_front*.png` | `OVERLAY_FRONT_EXTREME_DIESEL_ENGINE[_ACTIVE][_GLOW].png` | as above |

## Planetary Satellite

The Planetary Satellite is a copy of GTNH's Planetary Gas Siphon (GT5-Unofficial `MTEPlanetaryGasSiphon`, gtnhintergalactic;
LGPL-3.0 or later, <https://github.com/GTNewHorizons/GT5-Unofficial>; licence text in `licenses/GT5-Unofficial-LGPL-3.0.txt`).

| af9 file | GT5-Unofficial source (`src/main/resources/assets/`) | Changes |
|---|---|---|
| `af9-core/.../textures/block/satellite_casing.png` (+ `_ctm.png`, `.mcmeta`) | `gtnhintergalactic/textures/blocks/gasSiphon/SiphonCasing.png` | recoloured to the colours of Enriched Naquadah Trinium Europium Duranide (`tools/textures/satellite_casing.py`) |
| `kubejs/assets/gtceu/textures/block/multiblock/planetary_satellite/overlay_front*.png` (controller face) | `gregtech/textures/blocks/iconsets/OVERLAY_FRONT_PLANETARYSIPHON{,_GLOW,_ACTIVE_GLOW}.png` | animated while working: the orb breathes, a glint sweeps over it (`tools/textures/satellite_casing.py`) |

The six Neutron Ray Reflectors keep the plate of GregTech CEu Modern's Iridium Neutron Reflector
(`gtceu/textures/item/neutron_reflector.png`, <https://github.com/GregTechCEu/GregTech-Modern>, LGPL-3.0; copy in `tools/textures/gt_src/`),
each tier on its own colour ramp with a glow sweeping over it (16-frame strip + `.mcmeta`, `tools/textures/ray_reflectors.py`):

| af9 texture (`af9-core/.../textures/item/`) | Changes over the source |
|---|---|
| `iridium_ray_reflector.png` (+ `.mcmeta`) | recoloured cold silver; a glow band crosses it left to right |
| `osmiridium_ray_reflector.png` (+ `.mcmeta`) | recoloured blue steel; the band crosses it diagonally |
| `unobtainium_vibranium_ray_reflector.png` (+ `.mcmeta`) | recoloured violet; the band runs down it while it breathes |
| `tritanium_ray_reflector.png` (+ `.mcmeta`) | recoloured teal; the band crosses it left to right |
| `ceranium_ray_reflector.png` (+ `.mcmeta`) | recoloured amber; the band crosses it diagonally |
| `neutronium_ray_reflector.png` (+ `.mcmeta`) | recoloured crimson; the band runs down it while it breathes |

## Mk2 Orbital Array casings

`orbital_light_casing` (+ `_ctm`, and `_active_emissive`, its lit gold and chrome alone, for the glow while the station works) is derived from CosmicCore's `resonantly_tuned_virtue_meld_casing.png` (MIT, as below): its frame is kept and recoloured to warm gunmetal (`tools/textures/orbital_light_src.py`, base in `tools/textures/orbital_src/orbital_light_base.png`); the window (chrome and gold conductor tracks) is AF9's own.

The four structure casings (`orbital_combined_structure_casing` (+ `_ctm`), `orbital_truss_casing`, `orbital_girder_casing`,
`orbital_deck_casing`) are re-cut from GregTech CEu Modern's `gcym/stress_proof_casing.png`, `casings/solid/machine_casing_sturdy_hsse.png` and
`machine_casing_inert_ptfe.png` (LGPL-3.0; the sources are in `tools/textures/gt_src/`): the same shapes on a cool steel
colour ramp, with rivets and an inlay in AF9's teal (`tools/textures/orbital_mk2_casings.py`). The girder is the truss turned on its side.

The magnet casing texture is taken from **CosmicCore / Cosmic Frontiers** (`resources/assets/cosmiccore/textures/block/casings/solid/`;
textures in `block` are MIT-licensed per its license section, `licenses` in the archive), unchanged:

| af9 file (`af9-core/.../textures/block/`) | CosmicCore source |
|---|---|
| `orbital_magnet_casing.png` | `stellar_neutronium_grade_magnet.png` |

## Shock Capacitor Casing (Electric Implosion Compressor)

`shock_capacitor_casing.png` and `_ctm.png` are GregTech CEu's `machine_casing_stable_titanium.png` and its `_ctm.png`
(GregTech-Modern v7.5.3, LGPL-3.0, copies in `tools/textures/gt_src/`) with the hue moved from violet to teal
(`tools/textures/electric_implosion.py`).

## Certus Resonating Manufacturer

The Certus Resonating Manufacturer is a copy of TerraFirmaGreg's ME Resonance Fabricator (their id `me_assembler`) from
**TerraFirmaGreg-Team/Core-Modern** (commit `325b0835`, `MEAssemblerMachine`, `MEAssemblerRedstonePort`, `TFGPredicates`,
`TFGMultiMachines.ME_ASSEMBLER`, `TFGTRecipeTypes.ME_ASSEMBLER`) and **TerraFirmaGreg-Team/Modpack-Modern** (commit
`dd977368`, textures and crafting recipes), LGPL-3.0; licence text in `licenses/TerraFirmaGreg-Core-Modern-LGPL-3.0.txt`.
The structure and the recipe page are taken over; the Java is ported to AF9 Core (`MEResonanceFabricatorMachine`,
`ResonanceHatchPartMachine`) and the machine is registered in KubeJS
(`af9-core/src/main/java/com/af9/core/startup/machines/MeResonanceFabricator.java`). The budding grades, the wear and the redstone port are gone: the
Liquid Resonating Fluix in the Resonating Fluix Hatch stabilises the machine instead. The casings are GTCEu's Stable Titanium Machine Casing (`tools/textures/gt_src/`, LGPL-3.0) recoloured by
`tools/textures/resonator_casings.py` (cold steel for `ae2_machine_casing`, whose seams glow certus blue while the machine
works; graphite for `ptfe_black_casing`), joined by CTM. Recipe textures are TFG's.

The controller face is AF9's own: `kubejs/assets/gtceu/textures/block/multiblock/me_resonator/overlay_front*.png`
(`tools/textures/resonator_face.py`) — a certus crystal in a fluix heart with a ring of light around it.

The Liquid Resonating Fluix texture is built from Applied Energistics 2's own `fluix_block.png` and the palette of its `fluix_crystal.png` (AE2, LGPL-3.0; copies in `tools/textures/ae2_src/`, `tools/textures/litho_fluids.py`).

Not taken over: the shader maps (`_n`, `_s`) of the AE2 casing. The Manufacturer's recipes (`kubejs/server_scripts/mods/ae2/me_resonance_fabricator_recipes.js`) and the `OxygenatedCondition` (Ad Astra's oxygen instead of TFG's environment system) are copied from TFG's `me_assembler` recipes and `OxygenatedCondition`, 82 recipes; the three Spatial Cell Components are left out (TFG's UV LEDs).
Substitutions: TFG's `cryogenized_fluix` in the AE2 casing recipe is `gtceu:liquid_certus_quartz`; the Moon-only rule of its
recipes became a cleanroom condition. Its AE2 blocks are read by id, so AF9 Core compiles without AE2.

## Superalloy item textures

The silhouettes and shading of the Kovar, Inconel, Havar, Hastelloy and Stellite parts (`assets/gtceu/textures/item/material_sets/<alloy>`) are
recoloured from the SHINY icon set of **GregTech CEu Modern** (<https://github.com/GregTechCEu/GregTech-Modern>, LGPL-3.0), repainted
with a palette and grain per alloy by `tools/textures/superalloys.py`.

## Wire spool items

The three spool textures (`af9-core/.../assets/gtceu/textures/item/material_sets/dull/wire_spool{,_secondary,_overlay}.png`)
are from **StarT-Core** (<https://github.com/StarT-Dev-Team/StarT-Core>, LGPL-3.0 or later), unchanged. The
`wire_spool.json` models under `af9-core/.../assets/gtceu/models/item/material_sets/` are the same `item/generated`
models StarT-Core uses; they all point at the dull spool textures, which GregTech tints with the material colour.
Licence text in `licenses/StarT-Core-LGPL-3.0.txt`.

## Redstone etching

The etching chain (redstone nitrate and chloride, p-toluenesulfonic acid, redstone tri-p-toluenesulfonate) follows TerraFirmaGreg's
`recipes.etching.js` / `recipes.circuit_board.js` (Modpack-Modern, LGPL-3.0), rewritten for AF9's materials (`circuit_etching.js`).

## XPS circuit board

`af9-core/.../textures/item/xps/xps_board.png` is GregTech CEu Modern's printed wetware circuit board
(`wetware_printed_circuit_board.png`, <https://github.com/GregTechCEu/GregTech-Modern>, LGPL-3.0), recoloured: a sand laminate with
sanguinite-red traces (`tools/textures/xps_board.py`).

## Ceramic Circuit Boards

`kubejs/assets/gtceu/textures/item/plastic_circuit_board.png` and `plastic_printed_circuit_board.png` (they replace GT's) and
`af9-core/.../textures/item/ceramic/*_substrate.png` are GregTech CEu Modern's plastic circuit boards
(<https://github.com/GregTechCEu/GregTech-Modern>, LGPL-3.0) redrawn as ivory ceramic with copper traces, two clipped corners and four
drilled holes (`tools/textures/ceramic_boards.py`). The idea (a ceramic board in three tiers) is TerraFirmaGreg's
(<https://github.com/TerraFirmaGreg-Team/Modpack-Modern>, LGPL-3.0, `recipes.circuit_board.js`); the recipes are rewritten.

## Nuclear rework

The molten-salt reactor concept (graphite moderator line, FLiBe coolant, heat exchanger, actinide burner rods) follows the idea of
**TerraFirmaGreg Modern**'s nuclear line (<https://github.com/TerraFirmaGreg-Team/Modpack-Modern>, LGPL-3.0); no code, recipe or texture was
copied, the recipes and numbers are our own (`docs/nuclear-rework.md`). The new item textures are recolours of AF9's own thorium fuel
textures (`tools/textures/nuclear_items.py`). Licence text in `licenses/TerraFirmaGreg-Core-Modern-LGPL-3.0.txt`.

## Bio Vat

The Bio Vat is GTNH's Bacterial Vat (BartWorks `MTEBioVat`, GT5-Unofficial `src/main/java/bartworks/common/tileentities/multis/MTEBioVat.java`,
MIT licence of bartimaeusnek; GT5-Unofficial is LGPL-3.0 or later, <https://github.com/GTNewHorizons/GT5-Unofficial>; licence text in
`licenses/GT5-Unofficial-LGPL-3.0.txt`). Its textures:

| af9 file | GT5-Unofficial source (`src/main/resources/assets/gregtech/textures/blocks/iconsets/`) | Changes |
|---|---|---|
| `kubejs/assets/gtceu/textures/block/multiblock/bio_vat/overlay_front.png` | `OVERLAY_FRONT_DISTILLATION_TOWER.png` | none (converted to RGBA) |
| `.../bio_vat/overlay_front_active.png` | `OVERLAY_FRONT_DISTILLATION_TOWER_ACTIVE.png` | none (converted to RGBA) |
| `.../bio_vat/overlay_front_emissive.png` | `OVERLAY_FRONT_DISTILLATION_TOWER_GLOW.png` | none (converted to RGBA) |
| `.../bio_vat/overlay_front_active_emissive.png` | `OVERLAY_FRONT_DISTILLATION_TOWER_ACTIVE_GLOW.png` | none (converted to RGBA) |
| `.../bio_vat/overlay_front_paused.png`, `overlay_front_paused_emissive.png` | the idle face and its glow | copies of the idle ones |

The structure (5 x 4 x 5), the glass-tier gate and the output-fill bonus are taken from the original; the culture in the tank is drawn
(`BioVatRender`) instead of placed as fluid blocks. The radiation hatch and the petri-dish cultures are not ported.


## Dimensionally Transcendent Plasma Forge

The forge's three casings are GTNH's (GT5-Unofficial, LGPL-3.0 or later, <https://github.com/GTNewHorizons/GT5-Unofficial>; licence text
in `licenses/GT5-Unofficial-LGPL-3.0.txt`), copied (sources in `tools/textures/gtnh_dtpf/`, written by `tools/textures/dtpf_blocks.py`):

| af9 file (`af9-core/.../textures/block/`) | GT5-Unofficial source (`src/main/resources/assets/gregtech/textures/blocks/iconsets/`) | Changes |
|---|---|---|
| `dtpf_transcendent_casing.png` (Dimensionally Transcendent Casing) | `MACHINE_DIM_TRANS_CASING.png` | none |
| `dtpf_transcendent_casing_ctm.png` (+ `.mcmeta`) | — (our own sheet) | the connected texture: the bevel stays at the edge of a group of blocks, the plating runs on |
| `dtpf_injection_casing.png` (Dimensional Injection Casing) | `MACHINE_DIM_INJECTOR.png` | none |
| `dtpf_bridge_casing.png` (Dimensional Bridge Casing, idle) | `MACHINE_DIM_BRIDGE.png`, third frame | none |
| `dtpf_bridge_casing_active.png` (+ `.mcmeta`) | `MACHINE_DIM_BRIDGE.png` | none (animated, 4 frames) |
| `dtpf_bridge_casing_active_emissive.png` (+ `.mcmeta`) | `MACHINE_DIM_BRIDGE.png` | only the bright grid kept, for the glow |

The EV quest "EV Ceramic Circuit Boards" (`extreme_voltage.snbt`) follows TerraFirmaGreg's EV circuit board quest
(Modpack-Modern, LGPL-3.0, `ev__extreme_voltage.snbt`: the board and printed board as one quest), with af9 items and texts.

## Collision Containment Casing and Collision Shield Casing (Particle Accelerator)

`collision_containment_casing.png` / `collision_shield_casing.png` are GregTech CEu's `fusion_casing_mk3.png` and
`fusion_casing.png` (GregTech-Modern 1.20.1, LGPL-3.0, copies in `tools/textures/gt_src/`) with the hue moved to deep teal and
white-cyan (`tools/textures/particle_accelerator_casings.py`).

## Water Filter Casing (Water Filtration Plant)

`water_filter_casing` (`.png` and `_ctm.png`) are GregTech CEu's `watertight_casing.png` and its `_ctm.png` (GCYM, GregTech-Modern, LGPL-3.0,
copies in `tools/textures/gt_src/`) with a diagonal wire mesh in place of the plate field (`tools/textures/water_filter_casing.py`).

## Crucible items (fused quartz, tritanium)

The 3D item models of both crucibles (`models/item/fused_quartz_crucible.json`, `tritanium_crucible.json`) are TerraFirmaGreg's `tfg:quartz_crucible`
block model, and `fused_quartz_crucible_{side,top}.png` are its two textures; the tritanium textures are the same two recoloured
(`tools/textures/crucibles.py`). From **TerraFirmaGreg-Team/Core-Modern** (commit `d6a44863`), LGPL-3.0; licence text in
`licenses/TerraFirmaGreg-Core-Modern-LGPL-3.0.txt`.

## Litho light sources

`krf_excimer_laser`, `arf_excimer_laser` and `euv_light_source` (block textures) are redrawn after the **Blacklight** item of
GregTech CEu Modern (<https://github.com/GregTechCEu/GregTech-Modern>, LGPL-3.0; the sprite is kept as
`tools/textures/gt_src/blacklight.png`): the sprite itself, hue-shifted per tier, on a dark housing. Generated by
`tools/textures/blacklight_sources.py`.

## DTPF Module Casing

`dtpf_module_casing.png` and `dtpf_module_casing_ctm.png` are GregTech CEu Modern's `casings/gcym/atomic_casing.png` and `atomic_casing_ctm.png` (LGPL-3.0)
with the hue changed from purple to blue (`tools/textures/dtpf_module_casing.py`; the originals are in `tools/textures/gt_src/`).

## Large Chemical Reactor casings

`inconel_625_casing`, `inconel_718_casing` (+ `_ctm` sheets, `.mcmeta`) and `inconel_718_slope` (a plain copy of the 718 sprite) are GregTech CEu
Modern's Inert PTFE casing (`machine_casing_inert_ptfe` and `_ctm`, LGPL-3.0) recoloured onto the alloys' colours with every pixel kept in
place (`tools/textures/lcr_casings.py`).

## TerraFirmaCraft (Novigen rocks and plants)

Novigen's rock blocks and several plant textures are copied from **TerraFirmaCraft** 1.20.x
(<https://github.com/TerraFirmaCraft/TerraFirmaCraft>, commit `50393d9f30e1d02dc13691bf0562952776c798cd`), which is licensed under the
**European Union Public Licence v1.2 (EUPL-1.2)**. The licence text is in `licenses/TerraFirmaCraft-EUPL-1.2.txt` and ships inside the Novigen
jar as `LICENSE-TFC-EUPL-1.2.txt`. Copyright (c) Dries007, AlcatrazEscapee and contributors; based on work by Robert "Bioxx" Anthony and others.

Copied unchanged from `src/main/resources/assets/tfc/textures/block/` into `novigen/src/main/resources/assets/novigen/textures/block/`:

| Novigen file | TFC source |
|---|---|
| `<rock>.png`, `<rock>_cobble.png`, `<rock>_smooth.png`, `<rock>_bricks.png` for granite, diorite, gabbro, rhyolite, basalt, andesite, dacite, shale, claystone, limestone, conglomerate, dolomite, chert, chalk, quartzite, slate, phyllite, schist, gneiss, marble | `rock/raw/`, `rock/cobble/`, `rock/smooth/`, `rock/bricks/` `<rock>.png` |
| `foxglove_bottom.png`, `foxglove_top.png` | `plant/foxglove/3_lower.png`, `3_upper.png` |
| `wild_lavender.png` | `plant/perovskia/perovskia_2.png` |
| `eelgrass.png` | `plant/eel_grass/1.png` |
| `sea_lettuce.png` | `plant/manatee_grass/0.png` |
| `goldenrod.png` | `plant/goldenrod/goldenrod_2.png` |
| `primrose.png` | `plant/primrose/primrose_0.png` |
| `pulsatilla.png` | `plant/pulsatilla/pulsatilla_2.png` |
| `water_lily_bud_0/1.png`, `water_lily_flower_white/purple/yellow.png` | `plant/water_lily/water_lily_0/1.png`, `water_lily_2_white/purple/yellow.png` |

Copied unchanged from the release 3.2.30 for 1.20.1 (Forge) by `tools/gen_rock_cave_assets.py`, into `novigen/src/main/resources/assets/novigen/`:

| Novigen file | TFC source (`assets/tfc/`) |
|---|---|
| `textures/block/rock_cave/<rock>_gravel.png`, `<rock>_mossy_cobble.png` for the 20 rocks above | `textures/block/rock/gravel/`, `rock/mossy_cobble/` `<rock>.png` |
| `textures/block/rock_cave/shelf_fungus_top.png`, `shelf_fungus_bottom.png` | `textures/block/plant/artists_conk/artists_conk_top.png`, `artists_conk_bottom.png` |
| `models/block/shelf_fungus_0..4.json` (own texture names, hidden faces left out) | `models/block/plant/artists_conk_0..4.json` |
| `models/block/loose_template/<group>_1..3.json` (texture left open) | `models/block/rock/loose_<group>_1..3.json` |

Modified from the same release (recoloured from grey to a fixed green, EUPL): `textures/block/rock_cave/cave_fern.png` (`plant/sword_fern/sword_fern.png`),
`beard_moss_body.png` and `beard_moss_tip.png` (`plant/spanish_moss/body.png`, `tip.png`); `models/block/cave_fern.json` and `cave_fern_1.json` are TFC's
`models/block/plant/sword_fern.json`, made smaller.

Modified (recoloured from TFC's grey tint-textures to a fixed green, EUPL): `water_lily.png` (`plant/water_lily/water_lily.png`) and
`duckweed.png` (`plant/duckweed/duckweed.png`); the floating-pad model follows TFC's `template_floating_tinted(_flower)`. The animated
cattail (`cattail_top/bottom.png`) is our own pixel art, drawn by `tools/textures/cattail.py`.

Not copied from TFC: any TFC Java code (our worldgen is our own), TFC sounds and music, and TFC's 1.7.10 legacy code, which TFC says it
uses under a separate permission from its original author. Our other plant and kelp textures were generated by us.

Under the EUPL, anyone who receives the copied parts (a published modpack or mod jar) must be able to get their source and this licence;
modified versions of the copied files must stay under the EUPL (or a compatible licence such as GPL, LGPL, MPL, CeCILL). See `README` of
Novigen for where the source lives.

## Bushy Dynamic Trees leaves (Rainbow's Foliage: Polytone Edition)
`kubejs/assets/dtbop/blockstates/palm_leaves.json`, `kubejs/assets/dtenvironmental/blockstates/` and `kubejs/assets/dttconstruct/blockstates/` contain only our own blockstate JSON files. They point Dynamic Trees (Environmental / Tinkers' Construct) leaf blocks at the `*_bushy` models of "Rainbow's Foliage: Polytone Edition" by PoeticRainbow (https://modrinth.com/resourcepack/rainbows-foliage). No assets of that pack are copied; the pack itself must be installed and enabled for these to show bushy leaves.

`kubejs/assets/gtceu/` (rubber leaves) likewise only references the Rainbow's Foliage `template_leaves` model and `oak_leaves_bushy` texture by resource id; the pack must be installed.

## TerraFirmaCraft cave spike rules (Novigen cave formations)

`NovigenCaveFormations` follows the placement rules of TFC 1.20.x `CaveSpikesFeature` and `LargeCaveSpikesFeature` (1 in 8 carved cave air blocks, where no formation stands within 2 blocks, starts a small spike (TFC uses 1 in 5 without spacing; Janne found that too dense in big caverns), 1 in 167 a large one; spike sizes and the large cone's shape), re-implemented for Novigen's own formation blocks. TerraFirmaCraft is licensed under the EUPL-1.2 (licenses/TerraFirmaCraft-EUPL-1.2.txt).

The formation block models and collision shapes are TFC's own rock spike models (`assets/tfc/models/block/rock/spike_tip|middle|base.json`, `RockSpikeBlock` shapes, EUPL-1.2): plain full-height prisms 4, 8 and 12 px wide. Novigen's five thicknesses map onto them (tip and tip_merge use TFC's tip, frustum and middle use TFC's middle, base uses TFC's base). They replace the slice-tapered models of PR 273; the textures are the TFC rock textures listed above.

## Galaxy Space rocket models

The rocket models in `af9-core/src/main/resources/assets/af9/models/rocket/galaxyspace/` (`tier4rocket`, `tier4rocketgs`, `tier5rocket`,
`tier6rocket`: `.obj` + `.mtl`) and their textures in `.../assets/af9/textures/model/galaxyspace/`
(`rocket_tier_4`, `rocket_tier_4_launch`, `rocket_tier_5`, `rocket_tier_6`) are by **BlesseNtumble**, from
**GalaxySpace** (<https://github.com/BlesseNtumble/GalaxySpace>, `src/main/resources/assets/galaxyspace/`, commit `edce326c127b15ac387b6c0ba27d9b0e42a22eeb`).
GalaxySpace has no open-source licence file (All Rights Reserved), so these files are used **by the author's permission only**.

- **Permission:** BlesseNtumble replied on **Discord** to our collaborator Nova (novaozone187) that the models were reviewed and may be used
  inside our modpack ("you can use all of them"). The message is **in Discord only, not in this repo**; Janne has a screenshot of it. Janne also
  relays that AI-assisted coding is fine with the author. These files are for this modpack only; keep this credit and do not republish them elsewhere.
- **Changes:** none to the geometry or textures; each `.mtl` points at the copied texture path (`af9:textures/model/galaxyspace/...`).

The four rockets in `.../models/rocket/af9/` (`pencil_t4`, `cluster_t5`, `saturn_t6`, `ship_t7`) are **our own** models, only inspired by the
silhouettes of the Galaxy Space tier 4 to 6 rockets. Geometry and textures are generated by `tools/models/gen_rockets.py`; nothing is copied from Galaxy Space.

## Cargo Rocket model

The Cargo Rocket draws `saturn_t6` (see the rocket models above), our own Saturn V style stack from `tools/models/gen_rockets.py`.


## Moon terrain
The Moon's biome layout, surface rock noise, crater features and surface-rule layout are adapted from **TerraFirmaGreg-Team/Modpack-Modern** (`kubejs/data/tfg/worldgen`, commit `63e5395`), LGPL-3.0; licence text in `licenses/TerraFirmaGreg-Core-Modern-LGPL-3.0.txt`. Details: `docs/moon-terrain.md`.

## Snowy bushy leaves (Novileaves)
`novileaves/assets/*/textures/**/*_bushy_snow.png`, `*_bushy_snow.json`, `novileaves/assets/novileaves/models/block/template_leaves_snowy*.json` are generated by `novileaves/generate_snowy.py` from the opaque texels of the existing bushy leaf textures (own work, no third-party art). The look and the Fusion `match_block` "snow above" idea follow "Immersive Snowy Leaves" by Typpy San (MIT licence, https://modrinth.com/resourcepack/immersive-snowy-leaves); none of its files are copied. Needs the Fusion mod (SuperMartijn642) at runtime.
