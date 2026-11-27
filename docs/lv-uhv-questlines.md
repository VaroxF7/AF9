# LV to UHV questlines

What this change adds (all existing quests stay untouched; HV is handled by the separate HV quest PR):

| Tier | Chapter file | New quests |
|---|---|---|
| LV | `low_voltage.snbt` (new chapter, quest links to `path_lv`) | 31: hub, 12 basic machines, circuits and programmed circuit, EBF and cupronickel coils, maintenance, buses and hatches, steam/combustion/gas power, tips row (overclocking, over-tiering, covers), soldering alloy |
| MV | `medium_voltage.snbt` | 14: assembler, mixer, circuit assembler, aluminium, vanadium steel, annealed copper, multi smelter, pyrolyse oven, fluid rig, battery hull, three generators |
| EV | `extreme_voltage.snbt` | 9: power unit, 4A hatch, power substation, large turbine and engine, super tank, large miner, robot arm |
| IV | `insane_voltage.snbt` | 5: circuit assembler, parallel hatch, quantum tank, power unit |
| LuV | `ludicrous_voltage.snbt` | 5: parallel hatch, active transformer, laser pipe, quantum tank |
| ZPM | `zero_point_module.snbt` | 6: quantum tank, field generator, HPCA components, parallel hatch |
| UV | `ultimate_voltage.snbt` | 5: circuit assembler, parallel hatch, fusion Mk III, quantum tank |
| UHV | `ultra_high_voltage.snbt` | 5: assembler, energy hatch, quantum tank, checklist, "what comes next" |

Every tier has a "Welcome" hub; each "To next tier" quest is a dependency of the next tier's hub, so the road LV -> MV -> EV -> (HV, separate PR) -> IV -> LuV -> ZPM -> UV -> UHV is connected. Lang keys are `af9.quest.<tier>.*` in `kubejs/assets/kubejs/lang/en_us.json`.

## Sources and credits
Studied: Monifactory (LGPL-3.0), Cosmic Frontiers (LGPL-3.0), TerraFirmaGreg Modern (LGPL-3.0), GregTech Odyssey.
- Chapter layout ideas (hub, per-tier milestones, tips row) and the choice of milestone topics were adapted from Monifactory (https://github.com/Omicron-Industries/Monifactory) and TerraFirmaGreg Modern (https://github.com/TerraFirmaGreg-Team/Modpack-Modern). All quest texts are written for af9.
- Cosmic Frontiers quests were only read for ideas (they depend on Occultism, Malum, Embers); nothing was copied.
- GregTech Odyssey is All Rights Reserved: nothing was copied, no text or layout, only general ideas.
