# Refrigerants (and the circuit board etchant)

TerraFirmaGreg's R-22 and R-134a, made the way industry makes them, and the use they get here: they charge the Air
Conditioning Hatches of the Photolithography Line and Scanner (docs/semiconductor-factory.md §18).

Code: `AF9Materials.refrigerants` (materials), `recipes/gen/GenRefrigerants.java` (recipes), `recipes/gen/GenLithoProcess.java`
(the hatch recipes). Quests: chapter `etchants_refrigerants` (`tools/quests/gen_refrigerants_chapter.py` checks every mB amount
against the recipes). Voltages in this pack: MV 120, HV 480, EV 1,920, IV 7,680 EU/t.

## R-22: chlorodifluoromethane (EV)

```text
2 antimony dust + 5,000 Cl2 (circuit 1)                  -> 2,000 antimony pentachloride          HV 480    200 t
chloroform 1,000 + HF 2,000 (SbCl5 100, not used up)     -> R-22 1,000 + HCl 2,000                EV 1,920  300 t
```

## R-134a: tetrafluoroethane (IV)

```text
dichloroethane 1,000 + Cl2 2,000 (circuit 2)             -> tetrachloroethane 1,000 + HCl 2,000   EV 1,920  300 t
tetrachloroethane 1,000 (circuit 3)                      -> trichloroethylene 1,000 + HCl 1,000   EV 1,920  300 t
trichloroethylene 1,000 + HF 3,000 (chromium dust)       -> HCFC-133a 1,000 + HCl 2,000           IV 7,680  400 t
HCFC-133a 1,000 + HF 1,000 (chromium dust)               -> R-134a 1,000 + HCl 1,000              IV 7,680  400 t
```

## The hatches and the cooling loop

Crafting: each hatch has its assembler recipe with 144 mB soldering alloy (200 ticks) and a **faster alternative** (100 ticks) with
1,000 mB of the tier's refrigerant in the fluid slot instead: MV ammonia (R-717), HV isobutane (R-600a, the oil chain's alkylation cut),
EV R-22, IV R-134a. The hatch item is the same either way.

In the machine the hatch holds a refrigerant tank (500 mB x 2^tier: MV 2,000 ... IV 16,000) that **nothing fills directly** (no pipe, no
bucket, its screen only shows it). The machine tops it up from the **fluid input hatches of its structure that are in Auxiliary mode**:
put a fluid input hatch in the Line or Scanner, right-click it with a screwdriver (Primary <-> Auxiliary, a message says which), and feed
that hatch the refrigerant with a pipe or a bucket. An Auxiliary fluid hatch feeds no recipe; the machine moves refrigerant from it to the
hatches every half second, working or not, so the tanks are full when a print starts. While a print is cooled it uses up **2 mB per cooling unit and second**. A hatch is worth its tier's cooling units
(MV 1, HV 2, EV 4, IV 8) times the refrigerant's factor, rounded:

| refrigerant | factor | MV | HV | EV | IV |
|---|---|---|---|---|---|
| ammonia | 1.0 | 1 | 2 | 4 | 8 |
| isobutane | 1.25 | 1 | 3 | 5 | 10 |
| R-22 | 1.5 | 2 | 3 | 6 | 12 |
| R-134a | 2.0 | 2 | 4 | 8 | 16 |

An empty hatch cools nothing (status NO COOLING before a print); if a hatch runs dry during a print the cooling has lapsed and the
print breaks twice as often. A full tank lasts about 1,000 s of cooling with ammonia, less with a stronger refrigerant. Better refrigerants cool more and cost
proportionally more.

## The etchant (already in the pack, now with quests)

Every board tier is etched in redstone tri-p-toluenesulfonate instead of sodium persulfate
(`recipes/gen/GenCircuitEtching.java`, `Patches.circuitEtching`): redstone -> nitrate -> chloride (salt), p-toluenesulfonic acid from
toluene, thionyl chloride and sulfuric acid, then the two together; the sodium nitrate is turned back into nitric acid.

Open ends: TerraFirmaGreg's use of tetrafluoroethane as a nuclear coolant is not built.
