<div align="center">

# 🚀 AF9

### *Stranded in a broken galaxy. Build the rocket. Go home to **516B**.*

A **GregTech** modpack for **Minecraft 1.20.1** about rebuilding a lost civilisation from its ruins, and then outgrowing it.

![Minecraft](https://img.shields.io/badge/Minecraft-1.20.1-62B47A?style=for-the-badge&logo=minecraft&logoColor=white)
![Forge](https://img.shields.io/badge/Forge-47.4-E8761B?style=for-the-badge)
![GregTech](https://img.shields.io/badge/GTCEu_Modern-7.5.3-2F80ED?style=for-the-badge)
![Progression](https://img.shields.io/badge/Progression-LV_→_NVM-B24BF3?style=for-the-badge)
![Status](https://img.shields.io/badge/Status-in_active_development-F2C94C?style=for-the-badge)

[**The Story**](#-the-story) ·
[**Features**](#-what-makes-af9-different) ·
[**Progress**](#-whats-done-and-whats-cooking) ·
[**Docs**](#-docs) ·
[**Build**](#-build-from-source) ·
[**Credits & licences**](#-credits--licences)

</div>

---

## 🌌 The Story

Something happened on this planet. Nobody left alive can say exactly what, only that it nearly erased humanity and left behind
the **crumbling remains of a civilisation**: rusted machines, silent factories, half-buried labs.

You are one of the few survivors. You are also **a long way from home**: this planet sits in a galaxy that is not yours, and your
own universe, **516B**, is out of reach.

There is one way back: **build a rocket**.

But the planet cannot give you what it needs. The hull has to be made of **interplanetary materials**, forged with **technologies
borrowed from other civilisations across the whole galaxy**. So you will climb from steam and scrap to chip fabs, reactors, orbital
stations and star-forges, one tier at a time, and use every step of it to get off the ground.

---

## ⚡ What makes AF9 different

<table>
<tr>
<td width="50%" valign="top">

### 🔬 Realistic lithography
Quartz becomes polysilicon, polysilicon becomes crystal boules, boules become wafers. Wafers are printed at nine real process nodes,
from **350&nbsp;nm down to 1&nbsp;nm**, with vacuum, masks, resists, line versions and a break chance on every print.
Higher tiers print in **orbit**.

</td>
<td width="50%" valign="top">

### ⚗️ Chemical lines & petrochemistry
Real chains instead of "A + B = C": distillation, solvent extraction, polymer works, rare-earth cascades, refrigerants, a
platinum-group refinery and off-world oil. A **Chemical Plant** built from real GT pipes, and a modular **Distillation Facility**.

</td>
</tr>
<tr>
<td valign="top">

### 🏭 Processing lines
Ore, matte, leach, liquor, metal. Each line is a set of machines you wire together, with by-products that loop back
instead of piling up in a chest.

</td>
<td valign="top">

### 🛰️ Interplanetary automation
Rockets to the Moon, Ceres and a hand-made **Asteroid Field**. A **Space Elevator** that sends mining drones and pumping modules
out on timed expeditions. A **Planetary Satellite** as the only neutronium source. Logistics you have to design, not click.

</td>
</tr>
<tr>
<td valign="top">

### 🔋 A new GregTech progression: LV → NVM
A rebuilt tier ladder that runs all the way up to the **XPS** and **NVM** circuit generations. Atmospheric
simulation rooms, memristor and quantum-dot logic, and eleven quest chapters (`path_lv` to `path_nvm`) that give the order to do things in.

</td>
<td valign="top">

### 🧠 Reworked AE2
AE2 keeps its early game and changes everything after it. Processors are fab work. Storage scales with GregTech circuits
(MEGA cells IV → UHV). Networks run on **Compute Units** inside server racks, not on channels and power figures.

</td>
</tr>
</table>

### 🎯 Design pillars

- **Less grind, more clever recipes.** If a recipe is only a bigger number of the previous one, it does not ship. We would rather add
  one odd, memorable process than ten stacked multipliers. No parallel hatch above **64**.
- **Cool and unique recipe additions.** Blueprints and AI-designed chips, lunar-air rooms, supercooled coolants, wafer contamination, Mk2 upgrades that change how a machine works.
- **Our own block palettes.** Sci-fi, industrial, brutalist: connected-texture casings, glowing emissive faces, and
  multiblocks that extend one shared visual language so bases look designed, not scavenged.
- **Almost no Create.** Create is only used in the opening steam age today, and we are keeping it out of everything after that.

---

## 📈 What's done and what's cooking

### ✅ Built and playable

| | System | Summary |
|---|---|---|
| 🔬 | **Semiconductor fab** | Nine substrates and nodes, coater track, vacuum and break mechanics, Orbital Lithography Station and **Mk2 Array**, AF9's own chips (APU, MCU, ASIC, eDRAM/MRAM/FeRAM, VPU, TPU) |
| ☢️ | **Asteroid fission** | Uranium only from space. Brannerite, yellowcake, fuel rods, Extreme Reactors, plutonium, FLiBe coolant, Heat Exchanger, actinide burner rods |
| 🛰️ | **Space Elevator** | GTNH-style tower, motors, ore expeditions and liquid pumping missions |
| 🌠 | **Fusion & Plasma Forge** | Mk1 to Mega Fusion, the DTPF hall, strange matter and chromodynium plasma |
| 🧮 | **Computation** | CWU servers, expandable HPCA |
| 🧪 | **Chemistry works** | Platinum-group refinery, polymer works (Nylon, Kevlar), rare-earth works, refrigerants, lithium brine, water filtration, green chemistry (bio diesel, aromatics) |
| 🛢️ | **Off-world oil** | Oil Regolith in asteroids, fluid deposits, no overworld oil |
| 🔴 | **UHV superconductor & alloys** | Sanguinite, Ceranium, ceraquadalloy and a block palette of orbital casings |
| 🗄️ | **Datacenter** | Server racks, computing / hosting / storage / network modules, Evaporation Tower cooling, AE2 on Compute Units |
| 🌱 | **Agriculture Simulation Bed, Distillation Facility, Chemical Plant (test version)** | Multiblocks built to the house design rules |
| 🌍 | **Novigen** | AF9's own terrain generator: continents and islands, biome climates, layered rock, caves, rivers, villages. Replaces every other world-gen mod |
| 🎒 | **Starter kit & guide book** | First-join kit and an in-game Patchouli guide |

### 🛠️ In progress

| | Work | State |
|---|---|---|
| 🧠 | **Dynamic recipes** (blueprints, AI models, AI Matrix, AI-designed chips) | Designed, partly implemented |
| 🚀 | **The homecoming rocket** | Rocket tiers 1 to 4 and the Asteroid Field exist. The final return ship and its quest chapter are still being built |
| 📜 | **Quest chapters** | Tier chapters exist. EV questline gaps and some rocket and compressor textures still to fix |
| 🔋 | **NVM and beyond** | XPS and NVM circuits exist. The late-game tiers are still being filled with recipes |
| 🧱 | **Block palettes** | More casings, plating and decor for base building |
| 🌍 | **Novigen polish** | Mountain smoothing, coastlines, tree and cave tuning, GPU-accelerated height generation (off by default, experimental) |
| 👁️ | **Noviux** | Client-side far-terrain (LOD) renderer with shader support. Purely cosmetic, never touches the server |
| 💧 | **Streams Reflowing** | Kept as a standalone mod for now |

---

## 🔭 A taste of the content

<details>
<summary><b>🔬 The chip chain, from rock to 1&nbsp;nm</b></summary>

```text
quartz → metallurgical silicon → chlorosilanes → distillation → polysilicon
  → Czochralski boule (EBF, noble gas) → cut into blank wafers (9 substrates)
  → coater track: prime → anti-reflective coat → resist → bake
  → lithography (mask class, light source, vacuum, cooling, computation)
  → chip wafers, or broken wafers → cutter → dies → circuits
```

| Node | Light | Tier |
|---|---|---|
| 350 nm | i-line 365 nm | MV |
| 200 nm | KrF 248 nm | HV |
| 100 nm | ArF 193 nm | EV |
| 80 / 65 nm | ArF, then immersion | IV / LuV |
| 50 nm | ArF immersion, in orbit | ZPM |
| 20 / 7 nm | EUV, then high-NA EUV | UV / UHV |
| **1 nm** | **X-ray free-electron laser, orbit only** | **UHV** |

<img src="tools/textures/optical_src/wafers/tpu_wafer.png" alt="TPU wafer" width="120"/>
<img src="tools/textures/optical_src/chips/tpu_chip.png" alt="TPU chip" width="120"/>

Full spec: [`docs/semiconductor-factory.md`](docs/semiconductor-factory.md)

</details>

<details>
<summary><b>☢️ Uranium only from space</b></summary>

```text
Aluminised Hydrolox rocket → Ceres → Asteroid Field
  → Brannerite → yellowcake → uranium → fuel rods
  → Extreme Reactors → supercritical steam + plutonium
  → Fusion Reactor Mk1
```

No overworld uranium, no oil needed for the first flight, and a reactor whose waste becomes the next tier's fuel.
Full spec: [`docs/asteroid-fission.md`](docs/asteroid-fission.md), [`docs/nuclear-rework.md`](docs/nuclear-rework.md)

</details>

<details>
<summary><b>⚗️ Platinum-group refinery</b></summary>

<img src="docs/platinum-group-flow.png" alt="Platinum-group line flow" width="720"/>

Per batch of eight residue: 4 Pt, 3 Pd, 1 Au, 1 each of Rh, Ru, Ir, Os, with the reagents looped back.
Full spec: [`docs/platinum-group-metals.md`](docs/platinum-group-metals.md)

</details>

<details>
<summary><b>🛰️ Space Elevator expeditions</b></summary>

| Drone | Reaches | Time | Yield |
|---|---|---|---|
| Mk-I | Overworld asteroids | 20 min | 8 to 16 stacks of ore |
| Mk-II | + Nether | 33 min | 12 to 24 |
| Mk-III | + End | 47 min | 16 to 32 |
| Mk-IV | everything, including the exotic asteroid | 60 min | 24 to 48 |

Pumping modules do the same for fluids. Full spec: [`docs/space-elevator.md`](docs/space-elevator.md)

</details>

<details>
<summary><b>🗄️ Datacenter and the reworked AE2</b></summary>

Server racks hold modules (computing, hosting, storage, network, co-processing). An **Evaporation Tower** cools them with
ethanol-water coolant. AE2 networks run on **Compute Units**: one per network member, no channels, no AE power figures.
Full spec: [`docs/datacenter.md`](docs/datacenter.md), [`docs/ae2.md`](docs/ae2.md)

</details>

---

## 📚 Docs

| Topic | |
|---|---|
| Semiconductor fab | [`docs/semiconductor-factory.md`](docs/semiconductor-factory.md) · [`docs/transistors.md`](docs/transistors.md) · [`docs/solders.md`](docs/solders.md) |
| Space and fission | [`docs/asteroid-fission.md`](docs/asteroid-fission.md) · [`docs/nuclear-rework.md`](docs/nuclear-rework.md) · [`docs/space-elevator.md`](docs/space-elevator.md) · [`docs/planetary-satellite.md`](docs/planetary-satellite.md) |
| Chemistry | [`docs/chemical-plant.md`](docs/chemical-plant.md) · [`docs/distillation-facility.md`](docs/distillation-facility.md) · [`docs/polymer-works.md`](docs/polymer-works.md) · [`docs/rare-earth-works.md`](docs/rare-earth-works.md) · [`docs/oil.md`](docs/oil.md) · [`docs/green-chemistry.md`](docs/green-chemistry.md) |
| Metals | [`docs/platinum-group-metals.md`](docs/platinum-group-metals.md) · [`docs/alloys.md`](docs/alloys.md) · [`docs/superalloys.md`](docs/superalloys.md) · [`docs/uhv-superconductor.md`](docs/uhv-superconductor.md) |
| Computing and AE2 | [`docs/computation.md`](docs/computation.md) · [`docs/hpca.md`](docs/hpca.md) · [`docs/datacenter.md`](docs/datacenter.md) · [`docs/ae2.md`](docs/ae2.md) · [`docs/dynamic-recipes.md`](docs/dynamic-recipes.md) |
| Energy | [`docs/fusion-power.md`](docs/fusion-power.md) · [`docs/dtpf.md`](docs/dtpf.md) · [`docs/extreme-reactors.md`](docs/extreme-reactors.md) |
| Design | [`docs/multiblock-design.md`](docs/multiblock-design.md) · [`docs/orbital-casings.md`](docs/orbital-casings.md) |
| World | [`docs/novigen-stone-regions.md`](docs/novigen-stone-regions.md) · [`docs/novigen-mountain-rivers.md`](docs/novigen-mountain-rivers.md) · [`docs/novigen-gpu.md`](docs/novigen-gpu.md) |
| Getting started | [`docs/starter-kit.md`](docs/starter-kit.md) · [`docs/early-game.md`](docs/early-game.md) |

The full list is in [`docs/`](docs/). Java class map: [`af9-core/README.md`](af9-core/README.md).

---

## 🗂️ Repository map

| Path | What |
|---|---|
| `af9-core/` | The AF9 Core Forge mod: blocks, items, materials, machines and recipes |
| `gtceu-fork/` | AF9's fork of GregTech CEu Modern 7.5.3 plus a patch series |
| `novigen/` | Novigen, the terrain generator |
| `noviux/` | Client-side far-terrain renderer |
| `emi-fork/` | AF9's EMI fork (startup fix under Sinytra Connector) |
| `kubejs/` | Scripts and assets |
| `config/` | Configs and FTB Quests chapters AF9 changes |
| `docs/` | Design docs and the landing page |
| `tools/` | Lint, texture and quest generators |
| `licenses/` | Licence texts of copied or derived material |

---

## 🛠️ Build from source

```bash
cd af9-core
./gradlew build          # Windows: gradlew build
# jar → af9-core/build/libs/af9-core-<version>.jar
```

Needs **JDK 21** (every subproject's Gradle toolchain asks for 21). Versions are pinned in `af9-core/gradle.properties`.
The pack needs GregTech CEu Modern **7.5.3** (AF9's fork is in `gtceu-fork/`), Ad Astra **1.15**, KubeJS and Forge **47.4**.
Every client and the server need the AF9 Core jar. Check recipes and scripts without starting the game:

```bash
bash tools/lint/run.sh
```

There is no public release yet. AF9 is under active development and not packaged for download.

---

## 🙏 Credits & licences

AF9 stands on a lot of other people's work. Thank you.

GregTech CEu Modern · GregTech: New Horizons (Space Elevator structure and logic, platline method; the Space Elevator, Pico circuit,
Void Miner MK2/MK3, DTPF and Hyper-Intensity Laser Engraver textures, in GTCEu's connected-texture format via `tools/textures/`;
GT++ Volcanus controller face) · Ad Astra · KubeJS · LDLib · Jade · Curios · Extreme Reactors · EMI · AllTheMods ATM-9 (upstream pack).

**Copied or derived material keeps its original licence.** Licence texts are in [`licenses/`](licenses/):

- GT5-Unofficial (GTNH) and the GTNH-derived textures: **LGPL-3.0**, see [`CREDITS-textures.md`](CREDITS-textures.md)
- StarT-Core and TerraFirmaGreg-Core-Modern: **LGPL-3.0**
- TerraFirmaCraft rock and plant assets used by Novigen: **EUPL-1.2** (source of copied parts must be offered on release)
- Tectonic ideas reimplemented in Novigen: **MIT**, see [`docs/novigen-tectonic-credits.md`](docs/novigen-tectonic-credits.md)
- Sprez's Realistic Terrain Generator (the landmasses of Novigen's Arctic): **LGPL-3.0-only**, Copyright (C) Sprez and SRTG's contributors, see [`docs/novigen-arctic-credits.md`](docs/novigen-arctic-credits.md) and
  `licenses/Sprezs-Realistic-Terrain-Generator-LGPL-3.0.txt`
- Ad Astra: Giselle Addon (the Fuel Loader's logic, ported): **MIT**, Copyright (c) 2021 gisellevonbingen, see `licenses/ad-astra-giselle-addon-MIT.txt`; Ad Astra's own code is MIT too, its art is not used
- Four small mods that are part of AF9 Core now, rewritten for it: Blur (Copyright (c) 2017 tterrag; Forge port by dima_dencep), Snow Under Trees (bl4ckscor3),
  Crafting Station Fix (Saereth) and AI Improvements (BuiltBrokenModding): all **MIT**, see `licenses/Blur-MIT.txt`, `licenses/SnowUnderTrees-MIT.txt`,
  `licenses/CraftingStationFix-MIT.txt` and `licenses/AI-Improvements-MIT.txt`
- Create: Astral (the Shimmer Lakes, ported as the Moon's oil lakes): **All Rights Reserved**, used with the Astral team's permission (Discord reply, 2026-12-15), see `licenses/create-astral-permission.md`
- Terralith: licence forbids copying, so nothing of it is included
- *Create: High Technology* (datacenter idea): original code and art only, nothing copied

<div align="center">
<sub>AF9 · build the rocket · go home</sub>
</div>
