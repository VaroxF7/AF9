# Ashfall GT

GregTech CEu Modern 8.0.0 for Minecraft 1.21.1, ported to Minecraft 26.4 on NeoForge for the Ashfall modpack.
Where it comes from and its licence (LGPL-3.0): [UPSTREAM.md](UPSTREAM.md) and [LICENSE](LICENSE).

The mod id is still `gtceu`, so recipes, tags, ores and other mods find everything under the known names.

## Build

It needs our ports of Registrate and ModularUI. Publish them once, then build:

```
cd ports/registrate && gradlew publishToMavenLocal
cd ports/modularui-modern && gradlew publishToMavenLocal
cd ashfall-gtceu && gradlew build
```

The jar is in `build/libs`. It holds Registrate, ModularUI and Configuration, so nothing else has to be installed.
JEI, Jade, Curios, Applied Energistics 2 and CC: Tweaked are optional.

- `gradlew runGameTestServer` runs all machine tests.
- `gradlew runData` writes `src/generated` again. Run it after changes to blocks, tags or texts.

## Not in this version

These have no 26.4 version or were tied to the old renderer: KubeJS, EMI, Create, FTB, GameStages, the
Xaero, JourneyMap and FTB Chunks map layers, and the bloom effect with its options.
