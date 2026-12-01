# Novigen: rivers through mountains

Rivers follow one global course (`NovigenTerrain.riverField`). Where a course meets a massif there are two outcomes, decided by `NovigenTerrain.riverTunnelGate` (noise only, shared by real chunks, SeedGen and the carver):

- **The massif lets the river through** (about half of them, one slow noise with cells of ~800 blocks, so a whole massif is either passable or not): `NovigenColumns.carveMountainRiver` cuts a vaulted tunnel at sea level with water, rock pillars in the wide chambers, and an open portal where the flank is low. The tunnel narrows to nothing as the gate falls to 0 (a natural sump), so it never stops at a flat wall.
- **It does not**: the surface river fades out at the foot (`mountainTunnel` in `NovigenTerrain`), like a spring fed by the mountain.

Low hills and plains (`mountainMask` below 0.16) never get a tunnel; their rivers stay on the surface. The tunnels are on by default (config `riversThroughMountains`). Cave formations (`NovigenCaveFormations`) grow on the tunnel ceilings like in any other cave.
