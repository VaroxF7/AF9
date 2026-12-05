# Dynamic recipes: blueprints, AI models, the AI Matrix and AI-designed chips

> Status: **design, nothing implemented yet.** Requested by Janne (2026-12-02). Every number below is either
> marked **[JANNE]** (he gave it) or **[CHOICE]** (my placeholder: change it freely, the formulas stay). Open questions
> are in section 12. The numbers in the tables were generated from the formulas with a script, so they agree with them.
>
> This is an extra layer on top of GregTech's research (scanner -> data stick, Research Station -> data orb). GT's
> research stays exactly as it is. Reading list: `docs/multiblock-design.md` (house rules), `docs/hpca.md`,
> `docs/computation.md`, `docs/solders.md`, `docs/semiconductor-factory.md`.

## 0. Findings in the repo that shape the design

1. **GT's recipe lookup ignores NBT** (project memory, GT code lesson). Two recipes that differ only by the NBT of an
   input or output collide. So NBT is **never** what chooses a recipe here. A blueprint or a chip has its own item id per
   *kind* and per *tier*, the recipe is one fixed recipe per id, and the NBT is read by the machine (a recipe modifier
   or a recipe condition in Java) to change amounts, time and output NBT. This is the same trick GT's research uses (the
   data stick is a held, not consumed, item).
2. **The Quantum Computer was removed in October** (memory `expandable-hpca`, GTNH's one: the HPCA was made expandable
   instead). Janne's request uses "quantum computer" for a new thing that runs AI models and feeds an assembly line. This
   design brings back a **new, AF9-own** `af9:quantum_computer` multiblock for that job (section 8). Question Q1.
3. **The pack's UHV circuit today is the Wetware Mainframe** (`gtceu:wetware_processor_mainframe`, plasma soldering,
   `#gtceu:circuits/uhv`). The AI-made UHV chip is a second, harder-to-start, tunable route to the same tier (Q2).
4. **Existing parts the design reuses:** `af9:ai_acceleration_card` (UHV, TPU + memristor, DTPF compute card), the
   Advanced Circuit Manufacturer (`af9:advanced_circuit_manufacturer`, UHV, 300 A laser hatch, `CWUt` recipes), GT's
   optical computation (CWU/t) and data hatches, `af9:interconnect(_pallet)`, wire spools, high-grade / living / plasma
   solder, PBI. `af9:optical_ram` / `af9:optical_cpu` exist but are placeholders ("items only for now"), so the
   "highest-tier" chips used below are the printed strange-matter chips `af9:qram_chip` and `af9:qlos_chip`.
5. Hard rules kept: max 64 parallels, no Noviux code, no GitHub Actions, GT NBT lookup caveat (1), hatches only maximums.
6. The tier ladder used throughout: `V[t] = 8 * 4^t` (EU/t): LuV 32,768 · ZPM 131,072 · UV 524,288 · UHV 2,097,152 ·
   UEV 8,388,608 · UIV 33,554,432 · UXV 134,217,728 · OpV 536,870,912 · MAX 2,147,483,648. A **level** `L` counts
   casing tiers from LuV: LuV = 0, ZPM = 1, UV = 2, UHV = 3, UEV = 4, UIV = 5, UXV = 6, OpV = 7, MAX = 8.

## 1. The four ideas in one page

| Piece | What it is | Where the state lives |
|---|---|---|
| **Blueprint** | A unique, randomised recipe improvement for one recipe family. Has a grade and a quality Q. | NBT on the blueprint item |
| **AI Trainer** (your "AI multiblock") | 3x3x3. Button for effort 1-5 and model version 1-10. Trains a model, prints it on a card. | writes the card's NBT |
| **AI Matrix** | 3x3x3. Holds a model card, takes blueprints (later more items), improves them step by step, each step harder. | reads card, writes blueprint NBT |
| **Quantum Computer (QC)** | ZPM+ multiblock. Runs a card's model for an Assembly Line / the ACM: recipe discounts and per-craft chip design, paid in tokens. | reads card NBT |

Flow: dungeon chest / crafting / random machine output / Matrix calculation -> **blueprint** -> Matrix + model card
-> better blueprint. Trainer -> **model card**. QC + model card + blueprint + Assembly Line -> **dynamic recipe**
(faster, less fluid). QC + model card + ACM -> **AI chip** (UHV first).

## 2. Data model

All NBT lives under one compound `af9_dyn` so it never clashes with GT or AE2 tags. Versions go in `v` for migration.

### 2.1 Blueprint item

Item ids (one per recipe family, so recipes can tell families apart without NBT): `af9:blueprint_assembly`,
`af9:blueprint_chemical`, `af9:blueprint_circuit`, `af9:blueprint_smelting`, `af9:blueprint_fluid` [CHOICE: five
families to start, more are one registry line]. A blank/unresolved blueprint (`af9:blueprint_blank`) has no NBT and is
what crafting makes; it resolves into a family blueprint the first time it is put in a machine or the Matrix (the seed
comes from the world seed, the position and the game time so every world and every player gets different ones).

```
af9_dyn: {
  v: 1,
  kind: "assembly",          // equals the item family, checked by the machine
  grade: 3,                  // 1..6, section 2.3
  q: 438,                    // quality 0..1000 (permille), the number the Matrix improves
  q0: 260,                   // quality it started with (for the tooltip and "how far did I get")
  steps: 2,                  // improvements done (the Matrix's step counter n)
  seed: 8123498712398L,      // fixes the hidden affinities, makes it unique per playthrough
  aff: [412, 87, 903, 650],  // 4 hidden affinities 0..1000 derived from the seed, see 2.4
  tier: 5,                   // minimum machine tier index it works in (GT tier, EV = 4)
  src: "chest"               // chest | craft | machine | matrix (tooltip only)
}
```

### 2.2 Machine level and the effective quality

Blueprint tier `tb`, machine tier `tm` (GT tier index). The blueprint does nothing in a machine below `tb`. Above it the
machine gets headroom: `Q_eff = min(1000, Q * (1 + 0.05 * min(tm - tb, 6)))` [CHOICE: +5 % per tier up to +30 %].

### 2.3 Grades

| Grade | Name | Typical `tier` | Start quality `Q0` (grade base + seed roll 0..80) | Source |
|---|---|---|---|---|
| 1 | Draft | LV-MV | 100 + roll | crafting, common chests |
| 2 | Prototype | HV-EV | 180 + roll | crafting, random machine output |
| 3 | Engineered | IV-LuV | 260 + roll | dungeon chests, machine output |
| 4 | Optimised | ZPM-UV | 340 + roll | rare chests, Matrix |
| 5 | Refined | UHV-UEV | 420 + roll | Matrix only |
| 6 | Perfected | UIV+ | 500 + roll | Matrix only |

[CHOICE: the names, the bases and the 6 grades. Grades 5-6 are Matrix-only so late blueprints are earned, not found.]

### 2.4 What the affinities do

`aff[0]` shifts the time effect, `aff[1]` the fluid effect, `aff[2]` how much each Matrix step helps (+-15 %), `aff[3]` the
chance a Matrix step also adds a free bonus step (+-). With them two players with the same grade and Q still have different
blueprints. The seed is the only random input, so a blueprint can be re-derived and never needs a lookup table.

### 2.5 Model card (`af9:ai_model_card`)

One item. State:

```
af9_dyn: {
  v: 1,
  model: "<uuid-ish>",       // identity, tooltip only
  ver: 3,                    // model version 1..10 (set by the Trainer button)
  eff: 4,                    // effort used for the last training 1..5
  s: 482,                    // score S 0..1000, the one number everything reads (2.6)
  seed: 77123L,              // makes cards unique
  layers: [31,77,5,...8 ints], // cosmetic "weights": derived from seed+s, shown as a fingerprint in the tooltip
  steps: 12                  // number of training passes (cosmetic + used by the Trainer's re-training rule)
}
```

### 2.6 The score S of a model

`Smax(v) = 1000 * (1 - 0.6^v)` and the trained score `S = Smax(v) * (1 - e^(-0.35 * eff))`. Results:

| Version v | Smax |
|---|---|
| 1 | 400 |
| 2 | 640 |
| 3 | 784 |
| 4 | 870 |
| 5 | 922 |
| 6 | 953 |
| 7 | 972 |
| 8 | 983 |
| 9 | 990 |
| 10 | 994 |

| S by version \ effort | 1 | 2 | 3 | 4 | 5 |
|---|---|---|---|---|---|
| v1 | 118 | 201 | 260 | 301 | 330 |
| v2 | 189 | 322 | 416 | 482 | 529 |
| v3 | 232 | 395 | 510 | 591 | 648 |
| v5 | 272 | 464 | 600 | 695 | 762 |
| v10 | 294 | 500 | 646 | 749 | 821 |

Why the shape: each version gets 40 % closer to a perfect 1000 (diminishing returns, no version ever reaches it), and
effort has the same kind of curve, so the last effort level is expensive and the first one is cheap. **Approved**
means `S >= 300` [CHOICE]: below that the QC refuses to design chips. The cheapest way over the line is **v1 at effort 4**
(301), so the least approved model exists in the very first AI the player trains. Re-training a card with a higher version
or effort replaces `s` only if it is higher (a card never gets worse by accident).

## 3. Model derived factors (all read by every machine)

With `S` the score and `b` the **badness** of the model:

```
b = clamp( ((1000 - S) / 700)^2 , 0, 1 )          // 1 at the approval line S=300, 0 at S=1000
speed(S)   = 1 + S/500                              // Matrix runs this many times faster
cost(S)    = 1 / (1 + S/500)                        // Matrix energy multiplier (cheaper)
```

`b` drives chips (section 9-11). `speed` and `cost` drive the Matrix (section 6). `S/1000` drives the QC discount (section 8).

## 4. AI Trainer multiblock ("AI multiblock")

`af9:ai_trainer`, 3x3x3, placeholder look: copy the Large Chemical Reactor's shape (house rule: extend the pattern; a
dark brutalist casing plus a glowing core cube as the single hero, animated only while training). Minimum controller
tier LuV [CHOICE: so the first model exists before the ZPM QC]. Hatches maximums only: 2 energy, 1 data/computation reception,
2 item in/out, 1 fluid in (coolant), 1 maintenance. Controller UI: two number buttons **Effort 1-5** and **Version 1-10**
[JANNE: buttons for effort and version], a start button, a live readout of the expected S.

- Inputs: a blank `af9:ai_model_card` (assembler recipe, ZPM-ish cost, see 12), power, CWU/t, coolant.
- Output: the same card with `af9_dyn` written (section 2.5).
- **Version gating** [JANNE: higher version = smarter, faster, cheaper]: the version buttons unlock by casing level:
  `maxVersion = min(10, 2 * (L + 1))`: LuV casings train up to v2, ZPM v4, UV v6, UHV v8, UEV v10 [CHOICE].
- **Training cost** (per card, one operation, no parallels):

```
t      = 400 ticks * eff * 1.25^(ver-1) / speedUp(ver)      speedUp(ver) = 1 + 0.15*(ver-1)   // newer versions train faster
EUt    = V[LuV] * eff^2 * 1.3^(ver-1) * costDown(ver)       costDown(ver) = 1 / (1 + 0.10*(ver-1)) // and cheaper
CWU/t  = 8 * eff * 1.5^(ver-1)
```

Example: v1 eff 4: 1,600 ticks (80 s), 524,288 EU/t (16 A of LuV: the Trainer therefore needs a 4A-times-4 hatch plus a bit,
or a UV hatch: effort 4 is meant to need a bigger machine than effort 1) and 32 CWU/t. Example v5 eff 5: `t = 400*5*1.25^4/1.6 = 3,052` ticks,
EUt = `32768*25*1.3^4/1.4 = 1.67M`, CWU/t = `8*5*1.5^4 = 203` (202.5 rounded). Numbers are placeholders, the shape is the point: effort costs
roughly the square in energy, version makes the same effort cheaper and faster.

## 5. Where blueprints come from [JANNE: chests, crafting, random machine recipes, Matrix]

1. **Dungeon chests.** A loot function `af9:random_blueprint` (a `LootItemFunctionType`) rolls the kind, the grade (weights
   below) and the `seed` from the loot context's random. Added to vanilla dungeon, mineshaft, stronghold, desert/jungle
   temple, ancient city and bastion loot tables by a global loot modifier, so no table file is replaced. Grade weights
   [CHOICE]: G1 50, G2 30, G3 15, G4 5, G5/G6 never.
2. **Crafting.** `af9:blueprint_blank` (cheap, grade 1 on resolve) from paper + a circuit + ink-ish dye in the hand
   crafting grid; higher machine tiers make blank prototypes (grade 2 from an HV assembler, grade 3 from LuV).
3. **Random machine recipes.** A normal GT recipe with a *chanced output* whose result item is a blank blueprint; the item
   resolves on first use, so the chance is plain GT behaviour with no NBT in the recipe (important because of lookup).
4. **The Matrix** can *calculate* a blueprint (a "synthesise" job): data input + model card -> a new blueprint of grade
   `min(6, floor(1 + S/200))` with `Q0` as in 2.3.

## 6. AI Matrix multiblock

`af9:ai_matrix`, 3x3x3, same size and family as the Trainer (a second hero: a vertical plasma column, only while running).
One item slot for a model card (held, never consumed, like GT's data stick), item inputs for blueprints (and later other
items [JANNE]), item output. Hatches as the Trainer. The casing level `L` of the energy hatches / casings sets the **energy cap**:

```
cap(L) = 4 * V[LuV + L]            // 4 A of the casing tier  [CHOICE: 4 A]
```

Improvement step `n = 0, 1, 2, ...` on one blueprint (`n` is the blueprint's `steps`):

```
E_n  = V[LuV] * 2^n * cost(S)                      EU/t, the energy cost doubles every step
t_n  = 600 ticks * 1.5^n / speed(S)                time, 1.5x longer every step
dQ_n = (1000 - Q) * 0.30 * 0.85^n * (0.5 + S/1000) quality gained, shrinks every step, bigger for a better model
```

**Cap rule** [JANNE: stops at the machine energy cap until the casings are upgraded]: if `E_n > cap(L)` the Matrix does not
start step n and shows `NEEDS CASING UPGRADE: next step needs X EU/t, cap Y EU/t`. Upgrading the casings (hatches + casing
tier) raises `cap` by 4x per tier, which is 2 more steps (the cost doubles per step). A better model lowers `E_n`, so it also
buys steps.

Steps that fit under the cap, by model score and level (computed):

| Casing level | cap (EU/t) | S=300 (the minimum model) | S=650 | S=994 |
|---|---|---|---|---|
| LuV (0) | 131,072 | 3 | 4 | 4 |
| ZPM (1) | 524,288 | 5 | 6 | 6 |
| UV (2) | 2,097,152 | 7 | 8 | 8 |
| UHV (3) | 8,388,608 | 9 | 10 | 10 |
| UEV (4) | 33,554,432 | 11 | 12 | 12 |
| UIV (5) | 134,217,728 | 13 | 14 | 14 |
| UXV (6) | 536,870,912 | 15 | 16 | 16 |
| OpV (7) | 2,147,483,648 | 17 | 18 | 18 |
| MAX (8) | 8,589,934,592 | 19 | 20 | 20 |

Worked run: a Grade 3 blueprint, Q0 = 260, minimum model (S = 300) on UV casings. 7 steps fit:

| Step | EU/t | Time (ticks) | Q after |
|---|---|---|---|
| 1 | 20,480 | 375 | 438 |
| 2 | 40,960 | 562 | 552 |
| 3 | 81,920 | 844 | 630 |
| 4 | 163,840 | 1,266 | 684 |
| 5 | 327,680 | 1,898 | 724 |
| 6 | 655,360 | 2,848 | 753 |
| 7 | 1,310,720 | 4,271 | 776 |

Same blueprint with the best model (S = 994) on UEV casings: step 1 is 10,967 EU/t, 201 ticks, Q 592; step 4 gives Q 876; step 8
gives 946; step 12 (22.5M EU/t, 17,369 ticks) gives 964. So going from the minimum model to the best one is worth far
more than the first 5-6 steps of casing, and the later steps are a long, expensive tail on purpose ("harder, longer, more energy").

## 7. Dynamic recipe effect of a blueprint

When a machine whose recipe family matches the blueprint kind has a blueprint in its held slot and the machine tier >= `tier`:

```
q    = Q_eff / 1000
time  *= 1 - 0.50 * q          up to -50 % at Q 1000 (aff[0] shifts it by +-5 points)
fluid *= 1 - 0.30 * q          input fluids, up to -30 % (aff[1] +-3 points)
```

Rounded so it never reaches 0 and never changes item counts (item inputs are not discounted by blueprints: only the QC's
model-run does that for chips). Cap on stacking with the QC discount (section 8): the product of all time factors is clamped to >= 0.25
and fluid factors to >= 0.40 [CHOICE] so recipes can never become free.

## 8. Quantum Computer (new multiblock) and its token economy

`af9:quantum_computer`: a Mk1-sized rack-and-core multiblock (silhouette decided in the multiblock-design process; placeholder: 5x5x5 box with
a glowing core, house rules apply), **minimum casing tier ZPM** [JANNE]. It holds one model card and has a **QC link hatch**
that connects to an Assembly Line or to the Advanced Circuit Manufacturer (a part ability, like GT's data/computation hatch,
bridged by a cable-less adjacency: the host multiblock must have a QC link hatch next to a QC, or use the wireless variant later).

**Tokens** [JANNE]. Casing tier index `k = tier - ZPM` (ZPM 0):

```
tokens per operation = 1 * 2^k                    // "about 1 token per operation at ZPM, doubles every tier above"
throughput T(k)       = 100 tokens/s * 2^k        // ZPM max 100 tokens/s
```

| Casing | ZPM | UV | UHV | UEV | UIV | UXV | OpV | MAX |
|---|---|---|---|---|---|---|---|---|
| T (tokens/s) | 100 | 200 | 400 | 800 | 1,600 | 3,200 | 6,400 | 12,800 |

A host recipe asks the QC for a token *rate* `D` tokens/s for its whole run. Reading of "UHV circuit at ZPM voltage needs at least 50 tokens/s for one tick":
the craft's rate demand is 50 tokens/s (= 2.5 tokens per game tick) at best, and one QC at ZPM (100 tokens/s) can therefore feed **two**
best-model UHV chip crafts at once, but only **one** minimum-model craft (100 tokens/s, section 10). If the QC cannot give `D` the host
slows down proportionally (`speed *= min(1, T_free / D)`), it does not fail ("lose compute -> slower, not failed", as GT research and docs/recipe-logic-research.md 1B).
The QC draws power as its energy hatches' tier allows [CHOICE: `V[tier] * 2` per 100 tokens/s used].

**Discount on an Assembly Line recipe** [JANNE: time discount and more efficient fluid use, dynamically]. QC holds a card with score `S`,
the Assembly Line recipe has a base token demand `D_r = 5 * (recipe tier index - EV + 1)` tokens/s (EV = 5, IV = 10, ... UV = 30) [CHOICE]:

```
f_tok  = min(1, T_free / D_r)                  how fully the QC can feed this recipe
time  *= 1 - 0.40 * (S/1000) * f_tok           up to -40 % (the model), [CHOICE]
fluid *= 1 - 0.30 * (S/1000) * f_tok           up to -30 %
```

Example: S = 650, plenty of tokens: time x0.74, fluid x0.805. Stacked with a Q = 700 blueprint (time 0.65, fluid 0.79): time 0.481, fluid 0.636
(inside the clamp). The QC must also be **above the recipe's tier minus 1** (a ZPM QC will not discount a UV assembly line recipe) so the
casing upgrade path stays meaningful [CHOICE].

## 9. Chips as NBT items

An AI circuit is a normal item with `af9_dyn` NBT, one item id per tier (the recipe lookup caveat again): first `af9:ai_circuit_uhv`.

```
af9_dyn: {
  v: 1, tier: "uhv",               // GT tier name; the circuit tier (the item id also says it)
  s: 482,                          // score S of the model that designed it
  tok: 790,                        // token efficiency, permille, section 10: 1000 / (1 + b)
  en: 880,                         // energy usage factor, permille, section 10: 1000 / (1 + 0.25 * b)
  seed: 44123L,                    // unique design
  layers: [..8 ints]               // the "tiny local AI", cosmetic fingerprint of the design
}
```

The three **values** Janne asked for: *token efficiency* (`tok`), *energy usage* (`en`), *circuit tier* (`tier`). Chips of different
values do not stack (different NBT, standard Minecraft stacking). Using a chip: a recipe that consumes it multiplies **its token
demand by `1000/tok`** (so a 1000-tok chip is the baseline) and **its EU by `1000/en`** inside a recipe modifier; this never changes which recipe runs.
Whether `ai_circuit_uhv` also counts as `#gtceu:circuits/uhv` is open (Q2). The default I recommend is yes, so it is a second route
to every UHV recipe.

## 10. The cost law for chips ("do the maths")

One chip design is one craft in the ACM, with the QC giving tokens for the whole run. The **badness** `b` of section 3 decides everything.

```
materials_factor  m(b) = 1 + 9 b          // 10x at the approval line (JANNE: ~10x), 1x at a perfect model
time_factor       t(b) = 1 + 3 b          // 4x longer at the approval line
token_demand      D(b) = 50 * (1 + b)     // tokens/s, 50 at best (JANNE), 100 at the approval line
chip values       tok = 1000/(1+b)  en = 1000/(1+0.25 b)
```

| Model score S | b | Materials | Time | Tokens/s | RAM chips | CPU chips |
|---|---|---|---|---|---|---|
| 300 (least approved) | 1.0000 | 10.00x | 4.00x | 100 | 1,280 | 160 |
| 400 | 0.7347 | 7.61x | 3.20x | 86.7 | 974 | 122 |
| 500 | 0.5102 | 5.59x | 2.53x | 75.5 | 716 | 89 |
| 650 | 0.2500 | 3.25x | 1.75x | 62.5 | 416 | 52 |
| 800 | 0.0816 | 1.73x | 1.24x | 54.1 | 222 | 28 |
| 900 | 0.0204 | 1.18x | 1.06x | 51.0 | 152 | 19 |
| 950 | 0.0051 | 1.05x | 1.02x | 50.3 | 134 | 17 |
| 994 (v10 limit) | 0.0001 | 1.00x | 1.00x | 50.0 | 128 | 16 |

Rounding: `amount = base + round((m - 1) * base)`; so a (near) perfect model hits the base amounts exactly (128 / 16), the approval line hits
exactly 10x. Fluids and item counts scale by the same `m`. Time scales by `t`, EU/t stays at the recipe's voltage
(2,097,152, the UHV V already used by every ACM recipe) so the machine never exceeds its tier. Total EU is `EU/t * time`, i.e. the energy
cost scales with `t`, and it is the difference between a minimum and a starting design.

### The **minimum bill** for one UHV AI chip [JANNE's list, quantities are [CHOICE] where he gave none]

Machine: Advanced Circuit Manufacturer at UHV, laser hatch, computation hatch, QC link hatch. Recipe id `af9:ai_circuit_uhv`.

| Input | Amount (minimum) | Note |
|---|---|---|
| `af9:qram_chip` | **128** [JANNE] | "RAM chips of the highest kind": the strange-matter QRAM, finest substrate |
| `af9:qlos_chip` | **>= 16** [JANNE] | CPU chips: the quantum-dot CPU, same substrate |
| `af9:interconnect_pallet` | 8 [CHOICE] | = 64 interconnects ("interconnects" [JANNE]) |
| `gtceu:sanguinite_wire_spool` | 4 [CHOICE] | wire spools [JANNE], sanguinite is the pack's UHV trace metal |
| `gtceu:osmiridium_wire_spool` | 2 [CHOICE] | spools only, no loose fine wire [JANNE, 2026-12-02]; osmiridium is used in other UHV recipes |
| `gtceu:high_grade_solder` | 1,152 mB | the ZPM-era solder [JANNE] |
| `gtceu:living_solder` | 576 mB | UV [CHOICE] |
| `gtceu:polybenzimidazole` | 1,152 mB | same as the wetware mainframe |
| `gtceu:plasma_solder` | 720 mB | UHV [CHOICE]: same as the wetware mainframe's 720 mB |

Four fluids: the ACM's recipe type allows 4 fluid inputs, so this is the full allowed set (matches `multi("advanced_circuit_manufacturer", 16, 1, 4, 0, ...)`).
Base time `t0 = 600 ticks` [CHOICE] at 2,097,152 EU/t (1 A of UHV, the ACM's existing recipes use this) and `CWUt(64)` [CHOICE] so it also
needs an HPCA, as every other ACM recipe. Total base energy: `600 * 2,097,152 = 1.26 billion EU` per chip.

**Starting design (least approved model, S = 300, b = 1)**: ten times the bill, 4x the time (2,400 ticks = 2 min) and 100 tokens/s:

| Input | Amount |
|---|---|
| `af9:qram_chip` | 1,280 (20 stacks) |
| `af9:qlos_chip` | 160 |
| `af9:interconnect_pallet` | 80 |
| `gtceu:sanguinite_wire_spool` | 40 |
| `gtceu:osmiridium_wire_spool` | 20 |
| high-grade solder / living solder / PBI / plasma solder | 11,520 / 5,760 / 11,520 / 7,200 mB |

Total energy 5.03 billion EU. That is a deliberately huge first chip: it is the price of the *least* optimised AI model. A
mid model (S = 650, trained as v3 effort 5) costs 3.25x (416 RAM, 52 CPU, 1.75x time). The perfect model reaches the 128 / 16 floor
asymptotically, only with v10. The player's route to cheap chips is the whole training game: version, effort, Matrix improvement of the model's own tuning blueprint (see Q4).

Practical limit [flag]: 1,280 RAM chips in one run needs 20 slots; the ACM input recipe type has 16 *ingredient entries*
(not slots) so the recipe is legal, but the player needs a bus layout of 4 input buses (the ACM already allows 4). Cleanroom: sterile [CHOICE] like the wetware mainframe chain.

### Verification of the numbers

`b(300) = ((1000-300)/700)^2 = 1`, so `m = 10`, `t = 4`, `D = 100` (exactly as asked: ZPM's 100 tokens/s can only do
one starting-quality craft at a time). `b(994) = (6/700)^2 = 7.3e-5` so the extra is under 0.1 of a chip and rounds to nothing: the base amounts.
`T(UHV) = 100 * 2^2 = 400 tokens/s`, so a UHV Quantum Computer feeds four starting crafts at once or eight perfect ones.

## 11. What is implemented, in which PR (planned order, one branch each)

1. **Blueprints and NBT**: `af9:blueprint_*` items, loot function and modifier, blank + resolve logic, tooltip, `DynData` NBT helper
   class (`com.af9.core.dynamic`), unit tests of the formulas. No machines.
2. **AI Trainer**: multiblock, controller UI buttons, model card item, S formula, training recipe logic (a recipe modifier plus a custom
   screen). Placeholder 3x3x3.
3. **AI Matrix**: multiblock, improvement loop, cap rule, UI, blueprint synthesis job.
4. **Quantum Computer + discount hook**: multiblock, token budget (`IQuantumLink` part ability), Assembly Line time/fluid discount.
5. **Chip NBT + per-craft AI**: `ai_circuit_uhv` item, ACM hook that scales amounts/time and stamps the output NBT, `tok`/`en` consumer modifier.
6. **UHV chip recipe** in the ACM and its docs/EMI line (what it costs at each S).
Every PR also bumps `mod_version`, adds lang entries and a section to this file when behaviour differs.

## 12. Choices I made, and questions for Janne

Choices (all easy to change, formulas keep their shape):

- Names/ids, five blueprint families, six grades with the bases in 2.3, `Q_eff` headroom +5 %/tier, effects -50 % time / -30 % fluid.
- Score model: `Smax = 1000(1-0.6^v)`, effort curve `1-e^(-0.35 eff)`, approval line S = 300 (v1 at effort 4).
- Matrix: `V[LuV]*2^n*cost(S)` energy, `600*1.5^n/speed` time, gain `0.30*0.85^n`, cap = 4 A of the casing tier, minimum tier LuV.
- QC discount maxima -40 % time / -30 % fluid, token demand of Assembly Line recipes `5*(tier-EV+1)`, one QC per host.
- Chip bill quantities that Janne did not give: 8 interconnect pallets, 4 sanguinite spools, 2 osmiridium spools, the four
  solders and amounts, base time 600 ticks, CWU 64/t.
- Chip values: `tok = 1000/(1+b)`, `en = 1000/(1+0.25b)`.
- "Per operation" token reading (section 8) and "50 tokens/s for one tick" reading (50 tokens/s rate while crafting).

Questions:

- **Q1.** The old GTNH Quantum Computer was removed. Should the new `af9:quantum_computer` be a new multiblock as designed (my plan), or an HPCA mode?
- **Q2.** Should `ai_circuit_uhv` count as `#gtceu:circuits/uhv` (every UHV recipe accepts it) or be a separate chip for AI-only recipes? (Default: in the tag, in the last PR, with a config switch.)
- **Q3.** Which chips do you want as "highest RAM" and "CPU"? I used `qram_chip` / `qlos_chip`; `optical_ram` / `optical_cpu` are still placeholders.
- **Q4.** Can a *model card* itself be improved (by Matrix steps), or only blueprints? I assumed the model only changes by re-training in the Trainer.
- **Q5.** Max 64 parallels is respected (the Trainer and Matrix run one job, the ACM chip recipe runs at most 64 parallel with a parallel hatch, but each parallel
  needs its own tokens). OK?
- **Q6.** 1,280 RAM chips for the first chip is what 10x means. If that is too much to automate, I can instead scale time and energy by 10x and keep items at 3-4x. Which?

## 13. Implementation notes (where the code differs from this design)

Written while building PRs 1-6; the code wins where they differ.

- **Loot:** a global loot modifier (`af9:add_blueprint`) instead of a loot function; 35 % of the listed vanilla structure chests get one blueprint.
- **Trainer / Matrix:** one fixed GT recipe each (the modifier scales time and power); the model card and the blueprint of the Matrix sit in kept slots on its screen. The Trainer's computation (32 CWU/t) and the Matrix's are not scaled by settings. The Matrix's "synthesise a blueprint" job and the bonus-step affinity (`aff[3]`) are not built yet.
- **Quantum Computer link:** by distance (24 blocks) to a formed Quantum Computer, not by a link hatch part. Its tier is the tier of its energy hatches. It draws no power of its own yet. The discount is wrapped onto GT's Assembly Line definition (`QuantumLink`).
- **Chip design run:** the Advanced Circuit Manufacturer's recipes with the data key `af9_chip`. A parallel hatch makes a design run refuse to start (tokens are per design). There is no cleanroom condition (the manufacturer has no cleanroom ability), so section 10's "sterile" is dropped.
- **Chip amounts:** scaled with GT's content multiplier, so intermediate scores may differ by one item from the table (the 10x and 1x ends are exact).
- **`#gtceu:circuits/uhv`:** PR 6 adds the AI circuit to the tag (the recommended default of Q2). Remove `data/gtceu/tags/items/circuits/uhv.json` to undo.

### 13.1 Fixes after first review (2026-12-05)

- **Power stalls.** A training or Matrix step whose EU/t is above what the energy hatches give used to stall (GT suspends a multiblock after
  5 failed power attempts). Both now run on the supply there is: EU/t cut to voltage x amperage and the time stretched by the same factor
  (`DynMath.supplyFit`), so the energy of the run is unchanged.
- **Settings of the run.** The Trainer stamps the version/effort and the Matrix the step/score the run was *set up* with (stored when the
  recipe modifier runs), not what the buttons say when it finishes. A version above the casing limit is shown on the screen. The training's
  computation is scaled to `DynMath.trainCwut` (base recipe 32 CWU/t).
- **Blueprints have an effect.** The Quantum Computer has a blueprint slot. A resolved blueprint of the host's family (assembly: Assembly Line;
  chemical: Large Chemical Reactor; smelting: Electric Blast Furnace, Multi Smelter; fluid: Cracker, Vacuum Freezer) whose tier the host reaches
  multiplies the model's discount by `blueprintTimeFactor` / `blueprintFluidFactor` of its effective quality. The `circuit` family has no host yet.
- **Chip amounts** truncate like GT's recipe scaling (`DynMath.chipAmount`), so the doc table equals what the Foundry asks for.
- The chip's token/energy stats are still informational; no machine reads them yet.
