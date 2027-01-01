# Ashfall Core (MC 26.4, NeoForge)

The port of `af9-core/` onto Ashfall GT (`ashfall-gtceu/`): mod id `ashfall`, package `com.ashfall.core`.
Old `af9:` ids still answer (`registry/OldIds`); machines, recipe types and materials keep their `gtceu:` ids.

Needs Ashfall GT 8.0.0-ashfall.6. AE2, Jade, JEI, Powah (our port), Create and Sodium are optional.

Build: publish `ports/registrate`, `ports/modularui-modern`, `ashfall-gtceu` and `ports/powah` to mavenLocal, then `gradlew build`.

- `gradlew runServerCheck [-Pmachine=<id>]` builds every multiblock in all four directions and runs a recipe in it.
- `gradlew runLook -Plook=<item|sky|mk2|a machine id|jei:<recipe type>>` takes pictures in a client.

Textures and code taken from GT5-Unofficial, StarT-Core and TerraFirmaGreg are LGPL-3.0: see `CREDITS-textures.md` and `licenses/`
in the repository (both are in the jar under `META-INF/licenses`). In the tables there, `af9-core/.../textures/` is
`ashfall-core/src/main/resources/assets/ashfall/textures/` here.
