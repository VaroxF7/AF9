# Datacenter: Server Racks, cooling and modules

A port of the idea of *Create: High Technology* (data center) into the AF9 pack, built the GregTech way. Everything lives in
AF9 Core (`af9-core/.../datacenter/`, `startup/machines/DatacenterMachines.java`); the GT fork is untouched.

Licence: the original mod is All Rights Reserved and has no public source, so nothing was decompiled or copied. All code,
textures and models here are original and follow the mod's public description and screenshots only.

## Parts

| Block / item | What it is |
| --- | --- |
| Server Rack (`gtceu:server_rack`) | GT machine, 1 block, 3 bays, runs on GTCEu EU (accepts up to UV, 16 A) |
| Tall Server Rack | not an item: two Server Racks placed on top of each other, facing the same way, 6 bays (see below) |
| Evaporation Tower | GT multiblock: 5 x 5 cooling tower of GregTech casings, 9 to 12 high, a rotor holder in the roof |
| Computing / Badge / Hosting / Storage Bay / Network Module | items that slide into a bay |
| Ethanol-Water Coolant, Hot Ethanol-Water Coolant | GT materials (fluids), usable with pipes, pumps and hatches |

## Handling

- Right-click a rack with a module: it slides into the bay you hit. Empty hand on an installed module opens that module's
  page, empty hand elsewhere opens the rack page (power, heat, I/O buttons, overclock level). Sneak + empty hand slides it out.
- Heat: running modules give off heat. Ethanol-Water Coolant in the rack's tank is turned into Hot Ethanol-Water Coolant. No cooling means
  the rack overheats at 100 C and stops its modules until it is below 60 C.
- Tall rack: place a Server Rack on top of another one with the same facing and the two become a Tall Server Rack: the block
  models join into one cabinet and the screen lists all six bays (upper half first). Racks of a column pair up from the bottom
  (1st + 2nd, 3rd + 4th), a rack left over stays single. A tall rack works as one machine: EU, Ethanol-Water Coolant and Hot Ethanol-Water Coolant are one pool (whatever comes in at either block is balanced between the two blocks every tick / second, so 40 000 mB
  of each fluid), the modules draw from the pool, and heat, temperature and overheating are one for the cabinet (the lower
  half runs them; the heat counts as the average of the two halves). Only the modules and cells stay in their own bays. A module that does not fit into the clicked half goes into the other half.
- Hovering: the module under the crosshair gets a thin, nearly transparent grey outline (world), and so does the module row
  under the cursor in the screen. Modules are lit by the air in front of the rack (no brightness floor: dark at night, like
  the block next to it).
- Power: a rack needs GTCEu EU (energy input on every face except the front; fluid hatches/pipes too). It takes up to UV voltage at 16 A. **Every running module draws a base of 1 A of MV (128 EU/t) plus its own requirement on top**:

  | Module | Own requirement | Total (EU/t) |
  | --- | --- | --- |
  | Computing | 4 A MV (512) | 640 |
  | Computing, OC 1 (standard) | 8 A MV (1 024) | 1 152 |
  | Computing, OC 2 / 3 / 4 | 8 A HV / EV / IV (4 096 / 16 384 / 65 536) | 4 224 / 16 512 / 65 664 |
  | Badge | 1 A IV (8 192) | 8 320 |
  | Hosting | 2 A MV (256) | 384 |
  | Storage Bay | 2 A MV (256) | 384 |
  | Network | 1 A MV (128) | 256 |
  | Co-processing LV / IV / UV | 1 A LV (32) / 4 A IV (32 768) / 4 A UV (2 097 152) | own + 128 |

  Without enough power for all running modules, they stop. The numbers are chosen values (Janne gave Badge 1 A IV, Computing 4 A MV, OC 8 A MV); the **Server Rack Energy** page in JEI / EMI lists them for every module.
- Overclock (Computing Module, the **OC** button cycles the level 0 to 4, the module page lists the scale): level 1 is the standard overclock (8 A of MV, output x2, heat x2); every further level is a perfect-voltage overclock: the same 8 A one voltage tier higher, 4x the EU/t and 4x the output (x8, x32, x128), heat x2 per level.
- Overheating: from 70 C a hot rack slowly loses computing: its Computing Modules give a falling share of their CU (100 % at 70 C, 0 % at 100 C, shown on the rack page and the module page; other modules are not affected). At 100 C (0 %) the rack is fully overheated and turns all modules off until it is under 60 C. No smoke or steam particles and no red glow any more.
- Modules are **offline** after they slid in. Switch them on in the module page (or the rack page); they run only while the
  rack has the power for all running modules and is not overheated.
- Inputs: power and fluids only from the back, the sides, the top and the bottom, never the front (the module face).
- Computing units (CU): Computing Modules provide, Hosting Modules use. Touching racks share one pool.
- AE2: the server rack replaces the ME Drive. A **Storage Bay Module** holds 10 AE2 storage cells (any cell AE2 handles) and
  shows them to the ME network when it is running. A tall rack takes at most 5 Storage Bays. Every 5 running Storage Bays need
  one running **Network Module** to join the ME network; without a Network Module the rack does not connect at all. Every member of the ME
  network (each block that has a network node, the racks included) costs exactly **1 CU** (cables cost nothing), and so does every storage cell in a Storage Bay (1 CU; a cell above 16k costs 10 CU, the 1M 42 CU and 10 more for each tier above (4M 52, 16M 62, 64M 72, 256M 82), a creative cell 10 000 CU), taken from the Computing Modules of
  the racks in that network (less what their Hosting Modules use). If the CU do not cover all members, the racks give no storage
  to the network until they do. The controller shows the network's CU in Jade (members + cells / provided); the rack screen shows the same numbers and the coolant used per second. Cells write their contents into their item stack whenever they change. A tall rack is one AE2 participant (its node sits in the lower half). AE2 cables connect on every side except the front.
- Tall rack brace: a dark metal bar with a light edge and two bolts closes the gap at the joint of the two halves (drawn by the renderer, even in empty racks).
- Connected textures: neighbouring racks (side by side, stacked) join their outer faces; the module face is not joined.
- Co-processing Module: an AE2 crafting CPU does one recipe step a tick, plus one for each co-processor. Each running Co-processing Module gives co-processors (more steps a tick), shared evenly by the crafting CPUs of its tall rack (no module, no extra steps): the base module 2 (1 A of LV, 32 EU/t, 5 heat/s, 10 CU), the IV module 8 (4 A of IV, 32 768 EU/t, 8 heat/s, 15 CU, crafted from the MV module with IV parts) and the UV module 32 (4 A of UV, 2 097 152 EU/t, 12 heat/s, 25 CU, crafted from the IV module with UV parts), so a late-game rack does not need a rack full of them. The Crafting CPU itself now has 4 MiB and no built-in co-processors.
- Coolant use: 1 CU of the network's use takes 100 mB of Ethanol-Water Coolant a tick (2000 mB a second) while a module runs, shared between the racks of the network (a tall rack counts once). The same amount comes out as Hot Ethanol-Water Coolant. Fish Oil needs about three times as much.
- Coolant lines: a rack's coolant tank takes Ethanol-Water Coolant (or Fish Oil) from pipes, pumps and hatches on every face but the front; its hot tank is emptied the same way (a pump or pipe into the Evaporation Tower). The Coolant Distribution Unit was removed.
- Evaporation Tower: 5 x 5 footprint, built like GT's own towers from GregTech casings: Solid Steel Machine Casing plinth and
  deck, Filter Casing intake ring with the controller in its front row, a Clean Casing band above it for the hatches (energy,
  fluid in and out, parallel, maintenance), a Clean Casing shell that narrows to a waist (1 to 4 repeatable layers, so 9 to 12
  high) and flares again, the rotor holder in the middle of the deck. No blocks or models of its own. Recipe type `evaporation_cooling`: 10 mB Hot Ethanol-Water Coolant + 1 mB water gives 10 mB Cooling (1 s, LV, batch mode). The tower itself needs 1 A of LV (32 EU/t) in an energy hatch set to Auxiliary, every tick, whether it works or not: it keeps the rotor spinning and without that power it cannot process; the other energy hatch (Primary) pays the recipe only
  Fluid. Water is the coolant sink. The rotor holder at the top exhausts the evaporation effect (a smoke plume,
  `EvaporationEffect`), like the muffler hatch does.
- Fish Oil (GregTech's own) also works in a rack's coolant tank, much worse: a mB cools a third as much as the coolant and it is
  used up (no hot fluid comes back to recycle), so a rack on Fish Oil needs about three times the flow and a steady supply. 
- Looks: every module has three status lights; the lower two wander between off, green (on), amber and blue (standby) at their
  own pace (1 to 5 seconds), as in a real rack. A Storage Bay has ten upright cell slots side by side; each inserted cell slides in as a vertical bar in the colour of its item (the tier colour) with a glowing status light below it (green empty, blue in use, amber all types used, red full), so the cells can be told apart from outside.
- Sound: a rack makes no sound (the hum was removed).
- AE2 runs on CU, not on energy or channels (mixins in `mixin/ae2`, `client/NetworkStatusScreenMixin`):
  - A grid is **powered only with a server rack in it and CU for every member** (1 each); otherwise all its devices, the ME
    Controller among them, are offline. `EnergyServiceMixin` makes that CU state the grid's power state (checked once a second).
  - No AE power anywhere: devices draw nothing, nothing is stored or buffered, stored / maximum / usage / channel drain read 0.
  - No channels: `ChannelModeMixin` forces AE2's own INFINITE channel mode (config and saved grids included), so cables carry
    as many channels as the network needs; the channel passive drain is gone with the power use.
  - The ME Controller holds no energy at all (`ControllerPowerMixin`): no AE stored or maximum in its tooltip, nothing can be
    pushed into it, no Forge Energy (FE) capability.
  - The Network Details screen has no AE/FE unit button, no energy or channel-drain rows and a plain title.
  - Not changed: the energy cells, the energy acceptor and the other devices keep their own (now useless) buffers.
- Ethanol-Water Coolant is made in a mixer (see `DatacenterRecipes`).

## Placeholders

- Module functions: heat, power, CU numbers and the Storage/Network modules are real; Computing, Badge and Hosting pages are placeholder screens.
- The Interface Module was removed on request (for now). "Infrance Module" had been read as that.
- Not done: replacing AE2's channel limit globally with CU. Only the rack is bound to CU.

## Untested in game

Nothing here has been run in Minecraft. It compiles; the GUI layout, slide animation, module lighting, hover outlines, the
stacking of racks, connected textures, the power draw, the AE2 storage mounting, the tower pattern, effect and balance are unchecked.
