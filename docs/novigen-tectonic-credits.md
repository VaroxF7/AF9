# Novigen: Tectonic credits and what was taken

Tectonic by Apollounknowndev is licensed MIT (https://github.com/Apollounknowndev/tectonic). Its licence allows copying with the copyright
notice kept. Novigen uses these Tectonic ideas, all reimplemented on Novigen's own noise generator (no Tectonic file or JSON was copied):

| Novigen | Tectonic idea |
|---|---|
| `NovigenCaveField` cheese layers (`cave_layer` term) | `tectonic:caves` (`4 * square(cave_layer)` added to the cheese cavern value) |
| `NovigenCaveField` noodle tubes at 1/48 | `tectonic:cave/noodle` (ridge noises at 2.667x) |
| `NovigenCaveField.lavaTunnel` | `tectonic:lava_tunnel/ridges` and `total` (shifted ridge noise, 6..24 blocks above the world floor) |
| Depth cutoff under the surface | `tectonic:caves` depth spline (Novigen already had a roof taper; kept) |

Emerald Mountains: Tectonic itself does not define the biome. The look comes from Terralith's Emerald Peaks, whose licence forbids copying
its code or data, so `novigen:emerald_mountains` and its terrain shape are written from scratch (cold, high ridged green massif: noise-built branching ridge network with arête crests and ragged rock, with
moss, sparse spruce, emerald ore).

Not ported yet: Tectonic's underground rivers (disabled in the pack for now, see PR 147).
