# Noview: the AF9 fork of EMI

Noview is EMI 1.1.24 for Minecraft 1.20.1 (Forge) with three patches. The mod id stays `emi` (every addon and mixin that depends on
EMI keeps working), the mod list shows "Noview" and the jar is `Noview-1.1.24-af9.2+1.20.1+forge.jar`. The startup fix was **confirmed in game**
(2026-12-06, see "Status"), though the early loader that caused the crash was never identified.

* Upstream: <https://github.com/emilyploszaj/emi>, tag `1.1.24+1.20.1` (`upstream.properties`).
* Licence: MIT, (c) 2022 Emi. [`LICENSE-EMI`](LICENSE-EMI) is upstream's licence file, kept as the licence requires. All credit for EMI
  goes to Emi and its contributors; the fork only changes what `patches/` shows.
* `patches/*.patch`: the fork's changes, one `git format-patch` file per commit, applied in file name order with `git am`.
* `build.sh`: clones the tag, applies the patches and builds `:forge`; the jar is `emi-fork/dist/Noview-1.1.24-af9.2+1.20.1+forge.jar`
  (`dist/` and `.build/` are not committed).

## The problem

With EMI 1.1.24 in the pack the client stops at startup:

```
Mixin prepare for mod emi failed preparing GlobalMixin in emi.mixins.json: MixinTargetAlreadyLoadedException
Critical problem: emi.mixins.json:GlobalMixin from mod emi target dev.emi.emi.api.EmiPlugin was loaded too early.
  at ... MixinConfig.prepare ... MixinProcessor.select ... MixinTransformer.transformClass
  at ... ConnectorLoaderService$1.updateModuleReads (Class.forName "org.sinytra.connector.mod.DummyTarget")
```

`GlobalMixin` is not in EMI's source tree: `build.gradle` (`generateClassLists`) writes its bytecode, a `@Pseudo @Mixin` whose
`targets` are **every** EMI class that is not a mixin (hundreds). Mixin refuses a config when any one of its targets is already
loaded while the config is prepared, so one EMI class loaded before the first game-layer class transform kills startup. Sinytra
Connector's `DummyTarget` load is what triggers that first transform in this pack, and `EmiPlugin` is simply the first loaded
target the check meets. The class that loads it early was not identified (no mixin plugin or coremod in the 195 mods references it).

What `GlobalMixin` is for: it makes `EmiMixinPlugin.postApply` run on every EMI class, i.e. `EmiMixinTransformation.exposeSinners`
(a log warning that names other mods' mixins applied to EMI classes) and the `@Transform`/`@Extends`/... annotation processing.
On Forge that processing has no users: those annotations appear only in the `fabric/.../mixin/api/*Mixin` classes, which are
Fabric-only. So on Forge `GlobalMixin` only feeds a diagnostic.

## The patch

`0001`: for the `forge` project the generated `GlobalMixin` lists one class, `dev.emi.emi.runtime.EmiReloadManager` (a runtime
class nothing loads before the client is up), not all of them. The Fabric build is unchanged. The mod version becomes
`1.1.24-af9.1` (never `local`). Cost: the "tainted by" warning is only given for that one class.

`0002`: display name "Noview", `authors` names Emi as the original author, jar name `Noview-...` (`archives_base_name`); the mod id, packages and
licence are untouched.

## Status

Confirmed: Noviux LOD Test (1) starts cleanly with the `0001` jar and JEI 15.59 (stock EMI 1.1.24 stopped at startup). If the game ever stops again with `... was loaded too early` for another EMI class, the early loader is a different
problem (a mod touching EMI before mixin setup) and `GlobalMixin` can be dropped on Forge altogether (remove it from
`xplat/src/main/resources/emi.mixins.json` for the Forge build). Maintenance: re-apply `0001` on every EMI update.

## Patch 0003 (1.1.24-af9.2): null ingredients from JEI categories

Tinkers' Construct entity melting category hands `null` entries to JEI's `addIngredients` (JEI's API allows them and skips them). EMI's JEI
bridge (`JemiUtil.getStack`) passed them to `EmiStack.of`, which threw a `NullPointerException` ("Exception thrown adding adding JEI
recipe" in latest.log) and dropped the recipe from EMI. Null is an empty stack now.
