# Polymer Works: Nylon 6,6 and Kevlar

Two engineering polymers made the way industry makes them. Every intermediate is a real material: nothing jumps from
feedstock to polymer. All recipes run in the Chemical Reactor (the salt in the Mixer), HV to EV.

Code: `AF9Materials.polymerWorks` (materials), `recipes/gen/GenPolymerWorks.java` (recipes). Quests: chapter
`polymer_works` (`tools/quests/gen_polymer_works_chapter.py` writes it and checks every amount in its texts against the
recipes).

## Nylon 6,6

```text
benzene --(GT)--> cyclohexane
  cyclohexane + O2 (Co)                -> cyclohexanone + H2O              HV 480    300 t  circuit 5
  cyclohexanone + 2 HNO3               -> adipic acid (dust) + N2O + H2O   HV 480    300 t  circuit 6
  adipic acid + 2 NH3 (H3PO4)          -> adiponitrile + 4 H2O             EV 1,920  400 t
  adiponitrile + 4 H2 (Ni)             -> hexamethylenediamine (dust)      EV 1,920  400 t
  hexamethylenediamine + adipic acid   -> 2 nylon salt (dust)              MV 120   100 t  Mixer
  nylon salt + N2                      -> 288 mB nylon 6,6 + 2,000 mB H2O  HV 480    400 t
```

## Kevlar

```text
toluene + methanol                     -> p-xylene + H2O                   HV 480    200 t  circuit 1
p-xylene + 3 O2 (Co)                   -> terephthalic acid (dust) + 2 H2O HV 480    300 t
terephthalic acid + 2 SOCl2            -> terephthaloyl chloride + 2 SO2 + 2 HCl   HV 480   200 t

chlorobenzene + HNO3                   -> 4-chloronitrobenzene + H2O       HV 480    200 t  circuit 1
4-chloronitrobenzene + NH3             -> p-nitroaniline (dust) + HCl      HV 480    300 t  circuit 2
p-nitroaniline + 3 H2 (Ni)             -> p-phenylenediamine (dust) + 2 H2O  EV 1,920  400 t
p-nitroaniline + zincarry + 6,000 HCl    -> p-phenylenediamine + 4 ZnCl2 (dust) + 1,000 Hg + 2,000 H2O  HV 480  300 t  (zinc amalgam, no nickel)

NH3 + methanol                         -> methylamine (gas) + H2O          MV 120    200 t  circuit 3
maleic anhydride (fab chemistry) + 3 H2 (Cu) -> gamma-butyrolactone + H2O  HV 480    300 t
gamma-butyrolactone + methylamine      -> NMP + H2O                        HV 480    300 t  circuit 4

p-phenylenediamine + terephthaloyl chloride + 200 mB NMP -> 288 mB Kevlar + 2,000 mB HCl   EV 1,920  400 t
```

The two polymers are GT polymers (`.polymer(1)`), so GT adds their solidifier, plate and foil recipes. Catalysts
(cobalt, nickel, copper dust, phosphoric acid) are not consumed.

Open ends: the polymers have no use in AF9's own recipes yet (insulation and hazmat parts are the obvious first ones).
