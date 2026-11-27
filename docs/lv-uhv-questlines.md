# LV to UHV questlines (cluster style)

Full-size chapters in the style of Monifactory and Cosmic Frontiers: a gear hub in the middle, 6 to 7 themed clusters around it. Each cluster is a spine of hexagons (main goals) with small squares (steps and items), ending in a gear milestone; the "Tips and QoL" cluster uses optional rounded squares. HV is handled by the HV quest PR.

| Tier | Chapter file | Status |
|---|---|---|
| LV | `low_voltage.snbt` (new chapter, 66 quests, links to `path_lv`) | done in this PR |
| MV | `medium_voltage.snbt` (the 53 old quests stay; a new 37-quest map is added below them) | done in this PR |
| EV, IV, LuV, ZPM, UV, UHV | | planned, after review of LV and MV |

LV clusters: Power, Basic machines, Metalworking, Circuits, Chemistry, Blast furnace, Tips and QoL.
MV clusters: Aluminium and steel, Petrochem, MV machines, Power and storage, Tips and QoL. The MV hub depends on the LV "To Medium Voltage" quest, so the road is connected.

Lang keys: `af9.quest.lv.*` and `af9.quest.mv.*` in `kubejs/assets/kubejs/lang/en_us.json`.

## Credits
Layout idea and cluster structure adapted from Monifactory (https://github.com/Omicron-Industries/Monifactory) and Cosmic Frontiers (https://github.com/Frontiers-PackForge/CosmicFrontiers), both LGPL-3.0, and TerraFirmaGreg Modern (https://github.com/TerraFirmaGreg-Team/Modpack-Modern, LGPL-3.0) for the tips row. All quest texts are written for af9. GregTech Odyssey is All Rights Reserved: nothing was copied from it.
