# Datacenter: Server Racks, cooling and modules

A port of the idea of *Create: High Technology* (data center) into the AF9 pack, built the GregTech way. Everything lives in
AF9 Core (`af9-core/.../datacenter/`, `startup/machines/DatacenterMachines.java`); the GT fork is untouched.

Licence: the original mod is All Rights Reserved and has no public source, so nothing was decompiled or copied. All code,
textures and models here are original and follow the mod's public description and screenshots only.

## Parts

| Block / item | What it is |
| --- | --- |
| Server Rack (`gtceu:server_rack`) | GT machine, 1 block, 3 bays |
| Tall Server Rack (`gtceu:tall_server_rack`) | GT machine, 2 blocks tall (`af9:server_rack_top` is the upper half), 6 bays |
| Coolant Distribution Unit (CDU) | 2x2x1 GT multiblock, needs power (120 EU/t) |
| Evaporation Tower | GT multiblock with the 3D vent/rail look and a rotor holder on top |
| Computing / Badge / Hosting / Interface Module | items that slide into a bay |
| Cooling Fluid, Hot Cooling Fluid | GT materials (fluids), usable with pipes, pumps and hatches |

## Handling

- Right-click a rack with a module: it slides into the bay you hit. Empty hand on an installed module opens that module's
  page, empty hand elsewhere opens the rack page (power, heat, I/O buttons, overclock). Sneak + empty hand slides it out.
- Heat: running modules give off heat. Cooling Fluid in the rack's tank is turned into Hot Cooling Fluid. No cooling means
  the rack overheats at 100 C and stops its modules until it is below 60 C.
- Computing units (CU): Computing Modules provide, Hosting and Interface Modules use. Touching racks share one pool.
- CDU: pulls Hot Cooling Fluid out of touching racks, pushes Cooling Fluid in.
- Evaporation Tower: recipe type `evaporation_cooling`: 2000 mB Hot Cooling Fluid + 100 mB water gives 2000 mB Cooling
  Fluid. Water is the coolant sink. The rotor holder at the top exhausts the evaporation effect (a smoke plume,
  `EvaporationEffect`), like the muffler hatch does.
- Cooling Fluid is made in a mixer (see `DatacenterRecipes`).

## Placeholders

- Module functions: only heat and CU numbers are real. Each module's page is a placeholder screen.
- "Infrance Module" in the request was read as the **Interface Module**.
- The tower's look is made of block models (louvres, rails), not Janne's own model files, which we do not have.

## Untested in game

Nothing here has been run in Minecraft. It compiles; the GUI layout, slide animation, tower pattern, effect and balance
are unchecked.
