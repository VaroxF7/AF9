# Noviux: Distant Horizons style features (plan, 2026-11-14, local only)

Rules: cosmetic only (never touches/ticks the server), no visual or setting reductions for speed, works with Photon (Neovis) and without, one relaunch for the whole batch, own code (DH is LGPL, nothing copied). Wait for the "Upgrade Oculus" thread to finish before editing/launching; build on its latest source and jar.

## 1. Clouds over and against LOD terrain
Why vanilla fails (1.20.1, from reading ClientHooks/IrisTerrainPass, to be confirmed in game):
- vanilla renderClouds only meshes ~32 cells (384 blocks) around the camera, so clouds stop long before the LOD edge;
- it uses the vanilla projection (far plane = renderDistance*4 blocks), while the LOD depth in the main target uses Noviux's own near/far, so depth compare and far clipping are wrong;
- vanilla fog end is cancelled by ClientHooks.onFog, so clouds no longer fade out.

Plan (non-shader mode): NoviuxClouds, a replacement for LevelRenderer.renderClouds (mixin HEAD cancel when LOD active), drawn right after translucent terrain and the LOD water, before weather.
- Same cloud texture, 12 block cells, 4 high, same height/colour/time-of-day tint/speed as vanilla and the player's cloud setting (Fast/Fancy/Off).
- Near field: ordinary boxes (vanilla look, with sides). Far field: one slab (two planes) out to the LOD distance, fragment shader looks the cloud texture up per cell, shades tops/sides approximately, fades into sky colour with the LOD fog distance.
- Rendered with a matrix that matches the LOD depth (same near/far as the LOD viewport), depth-tested against the LOD depth so mountains poke through clouds and clouds hide far terrain correctly, no depth write for the translucent parts.
- Camera above or inside the cloud layer handled (backface/inside shading), no pop at the near/far field border (blend zone).

Shader mode (Photon): Photon draws its own clouds from depthtex, and the LOD depth is already inside the pack terrain pass, so sorting should already be correct; its cloud range is pack-defined. Only check/test, do not replace. Option for packs without own clouds (vanilla clouds disabled by pack): use NoviuxClouds via the composite fallback only if needed; decide after in-game test.

Reference found online: DH itself added cloud toggles/3-layer clouds (3.1.0-b) and the VulkanMod DH extension notes clouds are depth-tested against LODs; a Better Clouds issue shows other cloud mods draw clouds through LODs. I only read changelogs, not DH's code.

## 2. Other DH features worth adding (proposed, not started)
1. Fade/transition between vanilla chunks and LOD (dithered or distance blend, no hard seam) - partly there (exclusion band), would be a proper fade.
2. Earth curvature option (cosmetic bend of the far terrain, off by default).
3. Fog matching LOD distance: smooth distance fog into sky/horizon colour, biome-aware, plus optional height fog. (Noviux currently removes vanilla fog completely.)
4. Better far water: refraction/depth-colour, matching vanilla biome tint (partly done).
5. Far entities/block entities at LOD distance (DH has LOD entity rendering add-ons) - e.g. simple boxes for mobs, cosmetic only.
6. Night/sky: stars and moon must not be clipped by the LOD far plane; check sky-box vs LOD depth.
7. Weather: rain/snow fog or tint over far terrain, snow coverage on far terrain by biome.
8. Pre-generation helper UI: show how much of the chosen LOD distance is already stored (cosmetic status, uses existing FarFeeder, nothing is added to the server tick).
9. Config presets and a visible LOD debug overlay (levels/borders) for tuning.

## 3. Order of work
1. Clouds (non-shader), 2. fog/fade seam, 3. sky/stars/weather checks, 4. earth curvature (optional), 5. rest by Janne's picks. Everything built into one jar, one autotest launch via bench/launch.ps1 after asking Janne.

## 4. Janne's picks (2026-11-14)
Batch = clouds + smooth vanilla/LOD fade + better far water without shaders + built-in pregenerator.
- Pregenerator: toggle in the Noviux page, OFF by default. Generates (loads) only chunks inside the LOD radius around the player and stops when every LOD cell in that radius exists (progress shown), then idles. Chunk generation only, no other server-side change, no ticking. Builds on FarFeeder. Explicit exception to the "Noviux never touches the server" rule (2026-11-07), approved by Janne.
- Far water without shaders: biome tint, depth colour, soft shore/Fresnel sky reflection, no hard step between detail levels.
- Water biome borders (Janne): smooth blend of LOD water colour across biome borders (sample/blend water tint over neighbouring columns instead of a hard per-cell step). Same batch.
