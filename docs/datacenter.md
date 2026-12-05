# Datacenter: Server Racks, cooling and modules

A port of the idea of *Create: High Technology* (data center) into the AF9 pack, built the GregTech way. Everything lives in
AF9 Core (`af9-core/.../datacenter/`, `startup/machines/DatacenterMachines.java`); the GT fork is untouched.

Licence: the original mod is All Rights Reserved and has no public source, so nothing was decompiled or copied. All code,
textures and models here are original and follow the mod's public description and screenshots only.

## Parts

| Block / item | What it is |
| --- | --- |
| Server Rack (`gtceu:server_rack`) | GT machine, 1 block, 3 bays |
| Tall Server Rack | not an item: two Server Racks placed on top of each other, facing the same way, 6 bays (see below) |
| Coolant Distribution Unit (CDU) | 2x2x1 GT multiblock, needs power (120 EU/t) |
| Evaporation Tower | GT multiblock: 5 x 5 cooling tower of GregTech casings, 9 to 12 high, a rotor holder in the roof |
| Computing / Badge / Hosting / Interface Module | items that slide into a bay |
| Cooling Fluid, Hot Cooling Fluid | GT materials (fluids), usable with pipes, pumps and hatches |

## Handling

- Right-click a rack with a module: it slides into the bay you hit. Empty hand on an installed module opens that module's
  page, empty hand elsewhere opens the rack page (power, heat, I/O buttons, overclock). Sneak + empty hand slides it out.
- Heat: running modules give off heat. Cooling Fluid in the rack's tank is turned into Hot Cooling Fluid. No cooling means
  the rack overheats at 100 C and stops its modules until it is below 60 C.
- Tall rack: place a Server Rack on top of another one with the same facing and the two become a Tall Server Rack: the block
  models join into one cabinet and the screen lists all six bays (upper half first). Racks of a column pair up from the bottom
  (1st + 2nd, 3rd + 4th), a rack left over stays single. Each half keeps its own modules, tanks and heat; the screen shows the
  hottest half and the summed tanks. A module that does not fit into the clicked half goes into the other half.
- Hovering: the module under the crosshair gets a thin, nearly transparent grey outline (world), and so does the module row
  under the cursor in the screen. Modules are lit by the air in front of the rack (never darker than light level 9).
- Computing units (CU): Computing Modules provide, Hosting and Interface Modules use. Touching racks share one pool.
- CDU: pulls Hot Cooling Fluid out of touching racks, pushes Cooling Fluid in.
- Evaporation Tower: 5 x 5 footprint, built like GT's own towers from GregTech casings: Solid Steel Machine Casing plinth and
  deck, Filter Casing intake ring with the controller in its front row, a Clean Casing band above it for the hatches (energy,
  fluid in and out, parallel, maintenance), a Clean Casing shell that narrows to a waist (1 to 4 repeatable layers, so 9 to 12
  high) and flares again, the rotor holder in the middle of the deck. No blocks or models of its own. Recipe type `evaporation_cooling`: 2000 mB Hot Cooling Fluid + 100 mB water gives 2000 mB Cooling
  Fluid. Water is the coolant sink. The rotor holder at the top exhausts the evaporation effect (a smoke plume,
  `EvaporationEffect`), like the muffler hatch does.
- Cooling Fluid is made in a mixer (see `DatacenterRecipes`).

## Placeholders

- Module functions: only heat and CU numbers are real. Each module's page is a placeholder screen.
- "Infrance Module" in the request was read as the **Interface Module**.

## Untested in game

Nothing here has been run in Minecraft. It compiles; the GUI layout, slide animation, module lighting, hover outlines, the
stacking of racks, the tower pattern, effect and balance are unchecked.
