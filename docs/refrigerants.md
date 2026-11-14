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

## The hatches

The assembler recipe of each Air Conditioning Hatch took 144 mB soldering alloy as its one fluid. An assembler has a single fluid
slot, so the refrigerant **replaces** the solder: MV 1,000 mB ammonia (R-717), HV 1,000 mB isobutane (R-600a, the oil chain's
alkylation cut), EV 1,000 mB R-22, IV 1,000 mB R-134a. The hatches' behaviour (cooling units, 1 at MV doubling per tier) is unchanged.

## The etchant (already in the pack, now with quests)

Every board tier is etched in redstone tri-p-toluenesulfonate instead of sodium persulfate
(`recipes/gen/GenCircuitEtching.java`, `Patches.circuitEtching`): redstone -> nitrate -> chloride (salt), p-toluenesulfonic acid from
toluene, thionyl chloride and sulfuric acid, then the two together; the sodium nitrate is turned back into nitric acid.

Open ends: the refrigerants charge hatches only once; a loop that consumes refrigerant while cooling (and the TerraFirmaGreg
use as a nuclear coolant) is not built.
