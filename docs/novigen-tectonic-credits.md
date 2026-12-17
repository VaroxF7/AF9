# Novigen: Tectonic credits and what was taken

Tectonic by Apollounknowndev is licensed MIT (https://github.com/Apollounknowndev/tectonic). Its licence allows copying with the copyright
notice kept. Novigen uses these Tectonic ideas, all reimplemented on Novigen's own noise generator (no Tectonic file or JSON was copied):

| Novigen | Tectonic idea |
|---|---|
| `NovigenCaveField` cavern bonus (`caveCavernBonus`, default 0.1, 0 = vanilla) | Tectonic's "cheese additive" idea: a constant subtracted from the cheese cavern density so the big rooms grow wider |

Since 2026-11-28 the caves themselves are vanilla 1.18+'s own noises and formulas (`NovigenCaveField`, PR 229); the earlier Tectonic-style
layered caverns, noodle tubes at 1/48 and the lava tunnels (`lavaTunnel`) were removed, so they are no longer credited here. Tectonic's depth
cutoff under the surface is not used either: vanilla's own surface fade-out is.

Emerald Mountains: Tectonic itself does not define the biome. The look comes from Terralith's Emerald Peaks, whose licence forbids copying
its code or data, so `novigen:emerald_mountains` and its terrain shape are written from scratch (cold to temperate, high ridged green massif that fills the heart of its landmass: noise-built branching ridge network with arête crests and ragged rock, with
moss, sparse spruce, emerald ore).

Not ported yet: Tectonic's underground rivers (disabled in the pack for now, see PR 147).
