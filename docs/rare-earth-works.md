# Rare Earth Works: monazite and bastnasite to ten metals

The way industry separates the rare earths: open the ore, dissolve it, split light from heavy with an organic extractant
(D2EHPA), precipitate as oxalates, calcine, pull the elements apart in extraction cascades, reduce with calcium. GT's own
monazite and bastnasite recipes are untouched; this is the parallel, high-yield route.

Code: `AF9Materials.rareEarthWorks` (materials), `recipes/gen/GenRareEarthWorks.java` (recipes; generated, edit freely).
Quests: chapter `rare_earth_works` (`tools/quests/gen_rare_earth_chapter.py` checks every mB amount of its texts against the recipes).

Voltages in this pack: MV 120, HV 480, EV 1,920, IV 7,680, LuV 30,720 EU/t.

## The extractant (HV, chemical reactor)

```text
propene + CO + H2 (Co, circuit 1)            -> butyraldehyde                1,000 each        300 t
2 butyraldehyde (NaOH, circuit 2)            -> 2-ethylhexenal + H2O         2,000 -> 1,000+1,000
2-ethylhexenal + 2 H2 (Ni, circuit 3)        -> 2-ethylhexanol               1,000 + 2,000 -> 1,000
P2O5 + 4,000 2-ethylhexanol                  -> 2,000 D2EHPA + 1,000 H2O     400 t
```

## Opening the ores

```text
4 crushed purified bastnasite + 1,000 O2     -> 3 mixed rare earth oxides + 1,000 HF     EBF 1,800 K  480  400 t
2 crushed purified monazite + 3 NaOH + 1,000 water -> 2 hydroxide cake + 1 sodium phosphate (+25% thorium)  LCR 1,920  300 t
4 oxides  | 4 hydroxide cake + 6,000 HCl    -> 4,000 mixed RE chloride liquor (+3,000 | 6,000 water)       HV 480 300 t
4,000 liquor + 1,000 HCl (D2EHPA 100, not used up) -> 2,500 light RE chloride + 1,500 heavy RE chloride    LCR 1,920 400 t
```

## Oxalates and oxides

```text
NaOH + 1,000 CO                              -> sodium formate               MV 120   200 t
2 sodium formate                             -> sodium oxalate + 1,000 H2    EBF 1,800 K 480  200 t
3 sodium oxalate + 2,500 light chloride      -> 2 light oxalate + 6 salt     HV 480   200 t
2 sodium oxalate + 1,500 heavy chloride      -> 2 heavy oxalate + 4 salt     HV 480   200 t
2 oxalate (EBF 1,800 K)                      -> 2 oxide mix + 3,000 CO2      HV 480   300 t   (light and heavy)
```

## Cascades (large chemical reactor, 1,920 EU/t, 400 t, D2EHPA 100 not used up, 2,000 HCl in, 1,000 HCl + 1,000 water out)

| feed (4 oxide mix) | circuit | outputs |
|---|---|---|
| light | 1 | 1 lanthanum oxide, 2 cerium oxide, 1 praseodymium oxide |
| light | 2 | 2 neodymium oxide, 1 samarium oxide |
| heavy | 1 | 1 europium oxide, 1 gadolinium oxide, 1 terbium oxide |
| heavy | 2 | 2 yttrium oxide, 1 lutetium oxide |

## The metals: 5 oxide + 3 calcium + 1,000 argon -> 2 metal + 3 quicklime (EBF, 400 t)

| metal | coil | EU/t |
|---|---|---|
| lanthanum, cerium, praseodymium, neodymium | 1,800 K | 480 |
| samarium, europium | 2,700 K | 1,920 |
| gadolinium, terbium, yttrium | 3,600 K | 7,680 |
| lutetium | 4,500 K | 30,720 |

Praseodymium, gadolinium and terbium are bare element names in GT (no items): `ensureMetal` gives them dust, ingot and an EBF melt.

Open ends: the metals have no new uses yet (neodymium magnets exist in GT; terbium, lutetium and europium are the obvious
ingredients of later parts), and thorium from monazite has no use.
