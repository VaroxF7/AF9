# Voxy Forge 1.20.1 port - status (local only, personal use, never push or upload)

Licence rule: Voxy source is "All rights reserved, do not redistribute". Janne has the author's OK for personal use only.
This folder, voxy-src (clone) and every jar built from it stay on this PC. Not in git, not in CI.

## Layout
- bench/voxy-src: shallow clone of MCRcortex/voxy (dev, 5bf3335), never built.
- bench/voxy-forge: the port (ModDevGradle legacyforge, Forge 47.4.0, JDK 17 at C:\Program Files\Eclipse Adoptium\jdk-17.0.19.10-hotspot).
  Build: `JAVA_HOME=... ./gradlew.bat --no-daemon build` -> build/libs/voxy-forge-local-0.0.1.jar (about 80 MB, rocksdb/zstd/lz4/xz shaded).
- bench/launch.ps1: offline launcher for any instance folder (param -Instance full path, -World, -Xmx, -ExtraJvm).
- Test instance: bench/instances/af9-lod-test (7 perf mods + voxy jar; af9-lod jar moved to mods-disabled). World "New World".
  options.txt has pauseOnLostFocus:false (background launches otherwise pause the game and the sampler).
- Debug: bench/debug/voxy-colour*.png (dump of the LOD colour buffer at frames 3000 and 12000), stats line every 5 s in latest.log ("voxy stats").

## Works (checked in logs and Janne's screenshots)
- core + client rendering core compile, Forge glue (forge/ClientHooks, RenderHolder, FarFeeder, VoxyForge), AMD GL4.6 MDIC renderer starts.
- Far LOD terrain draws, 5 detail levels active (L0..L4), vanilla terrain fog pushed out via ViewportEvent.RenderFog (air fog only).
- Storage config loads (Serialization scans the mod jar root via ModList).
- FarFeeder (integrated server): loads chunks beyond view distance and ingests them.

## Open / next (agreed order)
1. Gap/overlap at vanilla edge: exclusion = render distance - 2 chunks (check on land view).
2. LOD colour/lighting: far water too dark/flat, check lightmap sampling and biome tint.
3. World importer for already explored terrain (WorldImporter was removed; needs 1.20.1 NBT/palette rewrite). FarFeeder covers part of this.
4. Oculus/Photon shader support (IrisUtil is a stub, IrisVoxyRenderPipeline was deleted; source in voxy-src client/iris + core/IrisVoxyRenderPipeline).
5. Settings screen + keybind (quality = subDivisionSize, max distance = sectionRenderDistance).
6. Cloud af9-lod (clean-room, VaroxF7/af9 branch claude/project-thread-ey7h01) is the fallback; do not mix code.


## Update 2026-11-06 (evening)
- Done since: exact LOD mask via mixin into Embeddium VisibleChunkCollector (forge/VisibleSections, 1.5 s delay for translucent/water sections), hook stage AFTER_CUTOUT_BLOCKS,
  water cells keep only top face, far feeder (generates chunks, FULL status) + server chunk-load ingest, Noviux page in Embeddium (F7 opens it), AMD VRAM query (GL_ATI_meminfo),
  Java 21 launcher default, leaf culling mixin (BlockOcclusionCache), leaf hole fill in model baking (1.20.1 leaf textures are transparent), SSAO option.
- Debug helpers (flag files in bench/debug): shot.flag (frame capture to game-shot.png), shaders-on.flag / shaders-off.flag (toggle shader pack at runtime).
- Not done: LOD with shader packs (Voxy draws nothing while a pack is active; drawing flat into the pack albedo gave only white outlines, needs the Iris style pipeline port),
  per-level seam fixes, live VRAM resize (not possible in place), world importer (feeder covers it).

## Update 2026-11-07
- Latest build (23:11 on 06.11., installed in af9-lod-test, game currently closed): Embeddium mixins now actually load (manifest MixinConfigs; before that the exact mask and leaf culling were inactive),
  water-surface sections are not used as LOD masks, LOD translucent (water) is discarded within the vanilla render distance (quads.frag, uniforms 10/11), band.flag debug dump, leaf hole fill, SSAO option.
- Still open: LOD with shader packs (Voxy off while a pack is active), water step between detail levels, retest results of the 23:11 build (water band, chunk holes, ghost leaves).
- Upscaling / frame generation request: existing Forge 1.20.1 mods GGTU (ForgeGGTU-1.2.2+mc1.20.1, ARR licence, temporal upscaling + frame gen x2-x6, needs Embeddium + Oculus) and
  Purescale (purescale-normal-forge-mc1.20.1-1.3.0, Apache-2.0, FSR1/XSSS/XAIS + frame gen). Waiting for the user's explicit OK before installing them in the bench instance (never the real one).

## Update 2026-11-07 (end of day, for tomorrow)
- Running build: LOD water discarded per chunk column where Embeddium draws water (WaterColumns + quads.frag uniforms 12/13, texture unit 7), leaf hole fill 0.8, FarFeeder in-flight cap perTick*12, fps in stats line, debug flags tp/nomask/nolod.
- Staged, NOT installed: ../voxy-forge-snapshot-build.jar adds F8 snapshot key (writes debug/band.txt + shot). Install it, restart, press F8 when the chunk hole shows (see-through rectangle in lakes, neither vanilla nor LOD) to get data.
- Open: chunk hole cause; render-scale slider reverting to 100 (log line "noviux: quality slider set" added); shader-pack LOD port (LOD off with packs); leaf look (ask: too light / too blurry / wrong pattern); VRAM setting; water walls at newly loaded chunks unverified.
- Blocked by permission classifier ("Code from External"): GGTU, Purescale (+cloth_config) in instances/af9-lod-test/mods-off, and Zink launch (launch.ps1 -Zink, Mesa 25.2.6 DLLs). Janne must copy/approve.
- Native baseline: ~118 fps at 1080p, test spawn view. Janne's own window is 5120x1440.
- 2026-11-07 09:50: water ring fix verified (see debug/fall.png). Zink measured: ~21 fps vs ~118 native (not worth it). Next build to fold in: match LOD water tint/alpha to vanilla (biome water colour), shader-pack stage 1 (Photon packed gbuffer writer: gbuffer_data_0/1 into colortex1/2, see shaders/program/gbuffers_all_solid.fsh + include/utility/encoding.glsl), extended far plane for packs (port Voxy MixinMatrixUniforms to Oculus 1.8.0).
- Debug flags now: tp.flag ("x y z [yaw pitch]"), nomask.flag, nolod.flag, nowater.flag, band.flag, shot.flag; F8 = band+shot.
- Rule from coordinator: do not teleport/restart the game while Janne plays.

## FSR 3 upscaler (added 2026-11-07, FSR thread; code complete, NOT yet built into the instance)
- What: temporal upscaling with a port of the AMD FidelityFX SDK FSR 3 upscaler (MIT; shaders derived from Kits/FidelityFX/upscalers/fsr3, licence copy in assets/voxy/shaders/fsr/LICENSE-FidelityFX.txt) to GL 4.6 compute.
  Passes: prepare inputs, depth mip, shading change pyramid + shading change, prepare reactivity, luma instability, accumulate (upsample+reproject+lock+rectify), RCAS. The SDK's single pass downsample (SPD) is replaced by per level 2x2 averages, auto exposure is not used (fixed exposure 1, LDR input).
  Motion vectors (camera only) come from fsr_motion.comp: depth + jittered/unjittered projection + previous view matrices. Moving entities/particles have no vectors (expect some ghosting there).
- Where: src/main/java/me/cortex/voxy/forge/fsr/ (FsrConfig, FsrFrame, FsrUpscaler, FsrMath, FsrOptions), mixin/MixinGameRendererFsr (SRG names m_109089_ renderLevel, m_253088_ getProjectionMatrix, no refmap), shaders in resources/assets/voxy/shaders/fsr/.
  Shared files touched (one line each): voxy.mixins.json, VoxyForge.java (registers FsrFrame), NoviuxOptions.java (adds FsrOptions.group() as second group of the Noviux page).
- How it works: GameRenderer.renderLevel head swaps Minecraft.mainRenderTarget (reflection on f_91042_) for a smaller TextureTarget and jitters the projection (Halton 2,3, 8*(display/render)^2 phases); tail swaps back, upscales into the real main target, GUI draws at full res.
  Off with Fabulous graphics. Config: config/noviux-fsr.properties (enabled, render_scale_percent 33-100, sharpness_percent). Debug: bench/debug/fsr.flag containing `on|off [scale] [sharp]` is applied at runtime; log line `noviux fsr stats:` every 5 s (fps, sizes, upscaler gpu ms).
- Offline test (no game needed): scratchpad harness FsrQuality renders a procedural scene and compares with a 3x supersampled reference: 67% scale static +4.2 dB over bilinear, 67% moving camera +3.8 dB, 50% moving +4.3 dB, native (100%) TAA +6.5 dB. FSR gpu cost on the 9070 XT: ~0.4 ms (1080p, 50%) to ~1.2 ms (5120x1440, 67%).
- Known limits / open: frame generation not implemented. Shader pack + deferred LOD draw (shaderLodExperimental) draws after the upscale at full res with a stale depth, so combine FSR with packs only after that path is reworked. Entity outline (glowing) targets are not scaled.

## 2026-11-07 late (usage limit hit, state for next session)
- Shader packs: new PackRenderPipeline (client/core) patches quads.frag (voxy_emitFragment) to write Photon's packed gbuffer (gbuffer_data_0 colortex1, data_1) + remapped depth, drawn into the pack's terrain FBO at AFTER_CUTOUT_BLOCKS (ClientHooks pack branch, PACK_FBO). Renderer rebuilds when pack state changes. Verified: LOD DOES draw (red/depth-0 test covered the sea), hotbar bug fixed by GlStateGuard.
- Source is restored to real albedo + real depth remap but NOT rebuilt/installed after that restore. Open problem: with the real depth remap Photon's own fog (BORDER_FOG in d4_deferred_shading.fsh, uses view distance vs far) washes the LOD into sky colour. Ideas: shorter pseudo-distance range, or patch pack fog / far uniform like Voxy's Iris port. Old composite-after-GUI approach (PackDepthCapture, DEFERRED_* in ClientHooks) is now unused.
- Dev instance: instances/af9-lod-dev (debug dir bench/debug-dev via -Dnoviux.debugdir through JAVA_TOOL_OPTIONS). Janne's instance af9-lod-test still has an older jar. FSR thread waits for my message before a combined gradle build.
- Debug flags: tp (x y z yaw pitch), cmd (chat command), esc, nomask, nolod, nowater, band, shot; F8 = band+shot.

## 2026-11-09 LOD perf thread (built, NOT yet installed in the ATM9 bench instance while the game ran)
- Measured (Janne, 1855x1401): after_entities stage 8.7 ms GPU with SSAO 24 spp ("best"), 3.3 ms with SSAO basic. So SSAO "new" mode was ~5.4 ms of the 8 ms.
- SSAO: AUTO now always = BASIC; new OFF mode (no compute pass, translucent draws straight into the colour target). Config v4 resets ssao_mode to auto.
- LOD selection: upstream Voxy splits a node when its projected area > sub_division_size^2 px, so voxels stay ~1-2 px on screen at any distance (levels DO coarsen, but the on-screen voxel size is constant, which looks like "1x1 everywhere").
  Added distance_coarsening (traversal shader uniform, default 1.0): threshold scaled by (1 + k*dist/1024)^2. 0 = upstream. Slider in the Noviux page. Config v4 caps quality_percent at 63 (sub division 64).
- pendingIngest backlog: stale entries (chunk unloaded again, already ingested on unload) were retried up to 200x behind a growing FIFO; now dropped for free in ClientHooks.onClientTick.
- Jar copy at bench/voxy-forge-perf-build.jar.

## 2026-11-10 falling water LOD fix (built, installed with next swap)
- ModelFactory face loop: LOD water kept only the top face; falling water (FlowingFluid.FALLING, waterfalls/full-height columns) now also keeps its 4 side faces so vertical streams are solid instead of thin broken streaks. Fluid-to-fluid faces are culled by the fluid mesher (mask XOR), only air/water borders mesh. Untested visually (game running). Jar: bench/voxy-forge-perf-build2.jar.

## 2026-11-10 resource reload + diagnostics (build3)
- VoxyForge registers a client reload listener (ClientHooks.RELOAD_PENDING); the render hook shuts the LOD renderer down once after a resource reload (pack on/off, F3+T) so LOD models re-bake with the new textures (LOD DB untouched, several reloads in a row rebuild once).
- Noviux diagnostics (F9 / tick box in the Noviux page): NoviuxDiagnostics ring buffer + screen; Logger no longer writes errors to the chat HUD; Mapper summarises removed blocks (one line + list in the screen).
- Falling water keeps side faces in LOD (ModelFactory).
- VisibleSections (exact LOD mask) is rebuilt from Embeddium's collector every frame, so no stale state after allChanged; sections being rebuilt are not 'built', so LOD shows there until they finish.

## 2026-11-12 NVIDIA compatibility pass (build voxy-forge-nvidia-build.jar, installed in af9-lod-test only)
- Audit result: Voxy's own GL code is upstream (developed on NVIDIA: subgroup size 32 path, NVX memory query, NV rep-frag test, sparse geometry buffer on NVIDIA+Windows). Port-specific fixes:
  - quads.frag waterCols sampler moved from texture unit 7 to 5 (unit 7 collided with the shader pack samplers of patched Iris LOD shaders, which start at unit 6).
  - Sparse geometry buffer (NVIDIA path): commit is clamped to the buffer end (the port's 1536 MB cap made "commit + 64 MB" run past the end = GL_INVALID_VALUE, last 64 MB of geometry lost).
  - GlStateGuard also restores GL_PROVOKING_VERTEX (Voxy's terrain draw left FIRST_VERTEX_CONVENTION set for the rest of the frame).
  - GlErrorTrace: debug messages filtered to type ERROR; synchronous debug output only for the first 3600 LOD frames (always in autotest/debugflags), it serialises NVIDIA's driver.
  - PackDepthCapture (composite fallback): depth copy format chosen from the real stored depth bits/type (MC creates the depth texture unsized, AMD reports 0x1902).
  - FrameGpu.vram() reads GL_NVX_gpu_memory_info on NVIDIA; Capabilities logs one "noviux gpu:" line (vendor, subgroup size, sparse, memory query, alignments).
- Test/debug switches: -Dnoviux.forceSparseGeometry=true (NVIDIA sparse geometry path on AMD, AMD has ARB_sparse_buffer 64K pages), -Dnoviux.dumpShaders=<dir> (every compiled program as the driver gets it),
  -Dnoviux.glcheck=true (glGetError per pipeline stage). Offline checker: bench/tools/glslcheck/GlslCheck.java (classpath in wcp.txt) (Mesa llvmpipe via bench/jre-zink: GALLIUM_DRIVER=llvmpipe MESA_GL_VERSION_OVERRIDE=4.6 MESA_GLSL_VERSION_OVERRIDE=460), checks NVIDIA limits too.
- Key NVIDIA vs AMD (9070 XT) GL limits: image units 8 vs 48, SSBO blocks per stage 16 vs 96, UBO blocks per stage 14 vs 36, max UBO 64 KB vs 4 MB, UBO offset alignment 256 vs 16, SSBO alignment 16 vs 4, compute shared 48 KB vs 64 KB, subgroup 32 vs 64.
- Shader diagnosis (Janne's question): ATM9 instance has the shader LOD switches off + no config/noviux-iris-shaders.enabled marker + no Oculus jar, so LOD vanishes with a pack. Oculus 1.8.0 lacks colortex16 (Photon distant LOD water data dropped).
- Found by the 2026-11-12 autotest (any GPU): Logger.record/liveStat touched VoxyCommon, whose static init runs Serialization.init(). Oculus loads the pack (and the Voxy patch, which logs a warning)
  during RenderSystem init, before Forge's ModList exists, so the config class scan failed and the world's voxy/config.json (LOD storage config) was reset and written without type info.
  Fixed: Logger uses FMLEnvironment.dist directly. Test world config checked: back to the default (ZSTD + RocksDB), LOD data untouched.
- Results: 8 autotest passes (no shaders, Photon Iris path, Photon reload/off/on, G-buffer fallback, composite; plain and forced sparse geometry): 0 GL errors, FPS same as before (115-119 at 1080p).
  Mesa (llvmpipe, Zink for the subgroup prefix sum) compiled all 70 dumped programs: 0 errors, 0 NVIDIA limit violations.
- Photon v1.4 notes (pack bugs, same on official Voxy): voxy_translucent never assigns fog_params (uninitialised, AMD reads 0), and vxDepthTexOpaque is not in its voxy.json sampler list so it reads texture unit 0 (block atlas).

## 2026-11-14 Neovis + shader terrain pass (build ../voxy-forge-terrainpass-build.jar, installed in af9-lod-test)
- Neovis = our Oculus fork (Mekalus 1.8.0.1 base, mod id `oculus`, LGPL, no Voxy code): colortex0-31 (MAX_COLOR_BUFFERS 32), block tags in block.properties (IRIS_TAG_SUPPORT 2), MC_MIPMAP_LEVEL, Iris 1.10 player/vehicle/selected-block uniforms.
  Source on GitHub VaroxF7/AF9 branch claude/project-thread-v4u8sx (folder neovis/), CI run 43391425475. Jar on the PC: ../neovis-ci/neovis-mc1.20.1-1.8.0.1-neovis.2.jar. Noviux now compiles against it.
  Test instance: oculus-mc1.20.1-1.8.0.jar moved to mods-backup/, Neovis jar in mods/. Old Noviux jar: mods-backup/voxy-forge-local-0.0.1.before-neovis.jar.
- Iris mode now works like upstream Voxy (forge/IrisTerrainPass):
  - viewport set up at HEAD of IrisRenderingPipeline.beginLevelRendering from Iris's CapturedRenderingState (gbufferModelView/Projection of this frame), so shadow/prepare/deferred passes read this frame's vx* uniforms;
  - LOD drawn inside Embeddium's CUTOUT terrain pass before ShaderChunkRenderer.end (forge/mixin/MixinDefaultChunkRenderer), Iris terrain FBO bound; nothing in the shadow pass;
  - the Forge AFTER_CUTOUT_BLOCKS hook only draws if the terrain pass did not (fallback, logs one warning); non-shader, G-buffer and composite paths unchanged (ClientHooks).
  - renderer lifecycle shared (ClientHooks.ensureRenderer); also rebuilds when the pack's block ID map object changes (Neovis rebuilds it once block tags arrive).
- Fixed: Photon's begin/prepare/deferred/composite programs (built before createSetupComputes) never got the vxDepthTexOpaque/vxDepthTexTrans samplers, because the patch
  reached the pipeline only at createSetupComputes. The patch is now also stored on the ProgramSet's PackDirectives (MixinPackDirectives) and read from there until then.
- colortex16 workaround gated: IrisShaderPatch.MAX_RENDER_TARGETS is read at runtime from IrisLimits (32 on Neovis = nothing dropped, 16 on old Oculus = old behaviour).
- GlStateGuard saves/restores 32 texture units (was 12): pack programs and patched LOD shaders use units above 11.
- Autotest 2026-11-14 (af9-lod-test, Neovis + this build, 1080p, vsync cap 120): Photon (voxy.json) IRIS pipeline, LOD drawn in the terrain pass (log line "drawing the LOD inside the shader terrain pass", no Forge fallback),
  6 views 117-118 fps, 0 GL errors, LOD triangle counts equal to the 2026-11-12 Iris run; reload, reload, off (NORMAL), on (IRIS) all fine; distant sea shaded by Photon (colortex16 path).
  Photon without voxy.json: PACK G-BUFFER path, 0 GL errors. No mixin failures. Logs/shots: bench/debug/autotest/1114-095615-neovis-photon-*, 1114-100017-neovis-novoxy-*.
- Main instance (ATM9 bench VulkanMod) 2026-11-14: Mekalus renamed to .jar.disabled (copy in neovis_swap_backup/), Neovis jar in mods/, this Noviux build installed (old jar + old voxy-config.json in neovis_swap_backup/),
  shader_lod_experimental + shader_lod_iris = true, config/noviux-iris-shaders.enabled created. shader_lod_gbuffer stays false there: the G-buffer fallback writes Photon's format, the other installed packs
  (Complementary, Bliss, Lumina, ...) have no voxy.json, so they get the composite fallback. Not launched: its last start (2026-11-13) crashed in the server tick (StreamsReflowing worldgen class, Mixin critical error), unrelated.
- 2026-11-14 fluid LOD fix (build ../voxy-forge-fluidfix-build.jar, installed in af9-lod-test; previous jar in mods-backup/voxy-forge-local-0.0.1.terrainpass.jar). Janne's test: stripes/patches on far river ice,
  oil spout column invisible from the side (only thin lines). Causes: the fluid mesher meshed water top faces against ice (2nd unsorted translucent layer right under the ice, with Photon it also
  overwrote colortex16 at random), and ModelFactory dropped all fluid side faces except FALLING. Fix: RenderDataFactory.fluidFaceHiddenBy (no fluid face against self-culling full-face blocks:
  ice, glass), RenderDataFactory.fluidAbove (fluid side faces only for cells with the same fluid above them, +y neighbour section checked for y=31), ModelFactory keeps fluid sides (drops bottom only).
  Autotest: 0 GL errors, 117-118 fps. Visual check by Janne pending. Main instance still has the terrain-pass build without this fix.
- 2026-11-14 fluid fix 2 (../voxy-forge-fluidfix2-build.jar, installed in af9-lod-test): flowing (non-source) fluid cells keep their side faces too (ModelFactory metadata bit 59, ModelQueries.isFlowingFluid),
  so spreading oil/water/lava shows short edges instead of floating plates. Source surface cells still top face only. Autotest: 0 GL errors, 117-118 fps.
  Janne's Photon "edit" = the test-only photon_v1.4_novoxy_test.zip, now moved to bench/shaderpack-tests (at-photon.ps1 copies it in for -Pack runs and removes it afterwards).
- 2026-11-14 VRAM settings (../voxy-forge-vram-build.jar, installed in af9-lod-test; autotest: detected 16191 MB via WGL_AMD_gpu_association, auto 4047/4047 MB, geometry 3328 MB, 0 GL errors): Noviux page group "VRAM for LODs" + "VRAM kept free for shaders & game" (MB, step 256, far left = Auto),
  config vram_lod_budget_mb / vram_shader_reserve_mb (0 = auto). client/core/VramBudget: detection (NVX total, AMD WGL_AMD_gpu_association GPU RAM, else free at startup),
  auto LOD budget = clamp(VRAM/4, 1536 MB + fixed part, 4096 MB + fixed part), auto reserve = max(2 GB, VRAM/4), fixed LOD part = model atlas (~535 MB) + 192 MB.
  Geometry buffer = budget - fixed part, capped so free VRAM - reserve stays >= 0, rounded to 64 MB; replaces the old fixed 1536 MB cap and upstream's free-1.5 GB rule.
  Cached geometry buffers are only reused when the size matches (RenderResourceReuse). Measured 2026-11-14 (Photon, 2558x1401): Noviux ~2.3 GB (geometry 1.5 GB reserved,
  atlas 0.54 GB, buffers 0.2 GB), Photon + game ~1.1 GB, 11.8 GB free of 16 GB.
- 2026-11-14 LOD render distance slider 64-512 chunks (slider values 32-256, config clamped to 2-16 at load). Build ../voxy-forge-dist-build.jar (includes VRAM + fluid fixes), install at next relaunch.
- 2026-11-14 perf (Janne: LODs cost ~130 fps): measured in Janne's session (2558x1401, Photon, rd 6, LOD 110 chunks, quality 50): LOD hook 3.2 ms GPU of a 5.4 ms frame, 1.75M LOD triangles,
  cost is linear in triangles (~1.5 ms per 1M) = vertex/primitive bound; opaque LOD shaders and cmdgen are identical to upstream. New: forge/VanillaCull + cmdgen.comp uniform 20: LOD sections
  completely inside the loaded+aged vanilla area (xz radius stops before the nearest not-ready column, max (rd-1)*16) get no draw commands (-Dnoviux.vanillaCull=false = off).
  Build ../voxy-forge-cull-build.jar (copied into af9-lod-test/mods) NOT measured yet: Janne asked to stop launching Minecraft (playing another game). Run bench/cull-batch.ps1 (cull-off vs cull-on) when allowed.
  Also fixed the bogus "ck.fboBindingQuery" split (it measured the frame interval).

## 2026-11-14 DH-style batch (build ../voxy-forge-dh-build.jar, NOT launched, compile + cloud shader compile check on the 9070 XT only)
Plan: PLAN-dh-features.md. Built on top of the tree as it was at 18:46 (includes the shader thread's ice/leaves work in the same sources).
- Pregenerator: FarFeeder is registered again (VoxyForge), but every handler returns at once while config farGeneration is false (default now false, config v5 resets it). When on: ring spiral out to the LOD render distance (sectionRenderDistance*32 chunks, circle),
  stops when the pass is complete (FarFeeder.status(), shown in the options tooltip, log line "pregenerator: pass over radius ..."), restarts when the player moves 8 chunks or the LOD distance changes. Noviux page group "Pregenerate chunks..." (toggle + chunks per tick).
  The edge-fade clamp to farGenerationRadiusChunks in NormalRenderPipeline was removed.
- Clouds: forge/NoviuxClouds. DimensionSpecialEffects.OverworldEffects subclass registered via RegisterDimensionSpecialEffectsEvent (replaces the overworld effects); renderClouds hook (Forge IForgeDimensionSpecialEffects) draws a ray-marched cloud layer
  (clouds.png, 12 block cells, height+0.33, 4 thick, vanilla colour/alpha 0.8/speed 0.03, Fast = flat) out to the LOD distance, depth-tested in the shader against the vanilla depth texture AND the LOD depth texture (published by NormalRenderPipeline.finish).
  Returns false (vanilla clouds) when a shader pack is active, the option is off, no LOD renderer, or after any exception (logged once). Config cloudsOverLods (default true), Noviux page tick box.
- Water: forge/WaterTintMap (1024x1024 RGBA8 world-space map, 16-block texels, toroidal) filled by RenderDataFactory.prepareSectionData for biome-coloured fluid voxels (ModelFactory.addBiome0 supplies biome water colours); quads.frag (TRANSLUCENT, both normal and patched variants) replaces the flat per-quad water tint
  with the bilinear map value (texture unit 4), so colours blend over biome borders. Normal (non-pack) path also adds a Fresnel term (more opaque / slightly brighter at grazing angles).
- NOT done: smooth vanilla<->LOD seam fade (needs an Embeddium chunk shader hook + an LOD overlap band, risky blind).
- 2026-11-14 seam fade, SMOOTH BLEND version (replaces the screen-door dither, jar ../voxy-forge-dh-build.jar 18:55, not launched, shaders compile-checked on the 9070 XT): in the last seamFadeChunks (default 4) chunks of the render distance the LOD is drawn too and alpha blended over the vanilla terrain with a
  smoothstep weight (0 at band start, 1 at the render distance). No Embeddium shader change any more (MixinShaderLoader removed). Pieces: SeamFade (state, once per frame from ClientHooks.fillMasks; only without shader pack, LOD drawn last frame, camera not in fluid),
  VisibleSections.shouldMask false for band sections, VanillaCull radius <= band start - 16, setup_stencil_depth.frag (locations 2/3: vanilla pixels in the band no longer hide the LOD in the LOD framebuffer),
  blit_texture_depth_cutout.frag (location 8 seamParams: mode 1 = main pass skips band pixels, mode 2 = band pass), NormalRenderPipeline.finish runs a second blit pass for the band (no depth test, no depth write, same blend), AbstractRenderPipeline.initDepthStencil sets the seeding uniforms.
  Config seamFade (true), seamFadeChunks (4). Check in game: band looks like a smooth colour fade, no LOD showing from deep underground (LOD pixels in the band are not depth tested against vanilla), entities/water at the band edge fine, cost of the wider LOD draw.

## 2026-11-14 Voxy feature port batch (jar ../voxy-forge-port-build.jar, compiled only, NOT launched, importers not run against real data)
Ported from bench/voxy-src (5bf3335), all client/background-thread only, nothing ticks or touches a server:
- commonImpl/importers/WorldImporter (1.20.1 rewrite: region reader, DataFixTypes.CHUNK upgrade, palette codecs, java.util.zip for zip import) and DHImporter (sqlite-jdbc 3.49.1.0 now shaded; zstd via zstd-jni, xz shaded, Integer.expand replaced because Java 17).
- forge/NoviuxCommands: /voxy reload, status, import world|raw|zip|current|bobby|distant_horizons, import cancel (Forge RegisterClientCommandsEvent). Bobby = region directory import of .bobby/<name>.
- client/ClientImportManager (action bar text + chat summary; boss bar not used, the 1.20.1 overlay map is private) + client/taskbar/Taskbar (Windows ITaskbarList3 via JNA, GLFW HWND, all calls on the game thread). ImportManager.isImporting added.
- forge/mixin/MixinClientLevel: setBlocksDirty tail hook (block removal on a section border re-ingests the section). Vanilla target addressed by SRG name m_6550_ because the jar has no mixin refmap; defaultRequire 0 means a miss only logs.
- forge/NoviuxDebugText: F3 line (noviux-<version>, colour = state).
- Already present before: MixinMatrixUniforms (vx uniforms), see voxy.iris.mixins.json.
- Skipped: Flashback compat (Flashback has no Forge 1.20.1 build to compile against), GPU selection (upstream hooks Minecraft.<init> before the window exists; Forge mods load after it, needs an early-window/coremod hook, low value), extra storage backends.
- 2026-11-14 far plane follows LOD distance (VoxyRenderSystem: far = clamp(sectionRenderDistance*512*1.75+512, 4096, 48000)) instead of fixed 48000: 3-7x finer depth steps, aimed at snow-layer flicker. Build ../voxy-forge-far-build.jar, compiled only, NOT launched. Reverse-Z still off (far trees vanish, cause not found; blit shader math looks right).
- 2026-11-14 oil: gtceu fluid.oil_medium.png is RGB 0,0,0 with alpha ~248 in the mod itself and tint is white, so LOD black matches the real texture; no change made. Photon LOD shadows not started (needs Photon shadow-pass design).

## 2026-11-14 Better Clouds integration (jar ../voxy-forge-betterclouds-build.jar, compiled + shaders link-checked on the 9070 XT, NOT launched)
Source: Qendolin/better-clouds branch 1.20.1 (Fabric only, yarn names), licence MPL-2.0 (file-level copyleft; copies keep their notices, licence text in assets/voxy/betterclouds/, local use only, never pushed). Reference copy in bench/betterclouds-src.
- Noviux cloud mode (CloudMode: VANILLA, BETTER, OFF, config cloudMode) replaces Embeddium's "Clouds" option: NoviuxOptions.replaceEmbeddiumCloudsOption swaps the option named options.renderClouds in whatever Embeddium page/group holds it for a cycling option; OFF also sets the game's cloud status to OFF, VANILLA/BETTER switch it from OFF to FANCY. At startup the game's cloud status wins.
- VANILLA = the existing NoviuxClouds (vanilla look out to the LOD distance, sorted against the LOD depth). BETTER = forge/bc/BetterClouds + BcGenerator: port of the Better Clouds renderer (instanced cloud cubes generated on a worker thread, stencil-counted coverage, shaded sky box pass; default preset). Differences: raw GL inside GlStateGuard, own projection with a large far plane (depth compared in linear space, converted back when written), the LOD depth buffer and LOD projection stand in for Distant Horizons' (reverse / zero-to-one depth flags passed as uniforms), generator buffer non persistent only, no Iris/Sodium-Extra/DH compat, no config GUI/telemetry/renderdoc/debug, only the default preset. Range = automatic (LOD distance clamped 768..2560 blocks, generation cost grows with its square) or the Noviux slider; opacity and brightness sliders.
- With a shader pack both modes return false (pack/vanilla path), so Photon keeps its own clouds. Underwater: no Better Clouds. Any exception: logged once, falls back to the vanilla mode.
- Shaders: assets/voxy/betterclouds/*.vsh|fsh (adapted: u_proj, u_lod uniforms), textures assets/voxy/textures/environment/cloud_*.png. Edited shared files: NoviuxClouds (accessors + mode switch), GlStateGuard (drawFramebuffer()), VoxyConfig (cloudMode + 3 Better Clouds fields), NoviuxOptions, VoxyForge (reload listener invalidates the renderer).
- 2026-11-15 LOD frame-rate profiling (no shaders, 512 chunks, bench scenes): opaque LOD draw costs a steady ~1.5-1.65 ms per million triangles in every view. Fragment shader replaced by a constant colour: no change (3.06 vs 3.10 ms), so it is not fragment bound.
  Rasterizer discard / simplified vertex shader runs also cost ~1.5 ms per Mtri (but those runs disable the Hi-Z occlusion, so triangle count jumps to 4M). Draw command merging (one draw per run of drawn faces in cmdgen.comp) was implemented and measured: no change (1.14 vs 1.14 ms, 3.09 vs 3.10 ms), so it is NOT draw-submission bound either; reverted.
  Lab switches kept (default off): -Dnoviux.lab.trivialFrag, .cullBack (4.7 vs 3.1 ms, worse), .vs=1|2, .rasterDiscard, -Dnoviux.translucentPrepass=false. Vanilla cull is worth ~6%. Builds: voxy-forge-lab2-build.jar, voxy-forge-final2-build.jar (= bcfix + lab switches).

## 2026-11-15 SeedGen port (Voxy SeedGen 0.3.1 by mobius, ARR; owner allows local copies: LOCAL ONLY, never push) - jar ../voxy-forge-seedgen-build.jar, compiled, NOT launched, NOT run
- Source: Modrinth voxy-seedgen 1.20.1 Forge jar (bench/seedgen-ref: jar, SRG->Mojang remapped jar via scratchpad Remap.java using namedToIntermediate.tsrg, decompiled with forgeflower). Package me.cortex.voxy.seedgen (README-LOCAL-ONLY.txt inside).
- Ported: terrain/ (world basis, density compiler, biome surfaces, trees, structures, nether/end columns), sample/, voxy/ (SeedFill driver, tile writer, ladder writer, coarse fill), compat/WorldgenCompat, config (config/noviux-seedgen.json), platform shim (Forge), resources assets/voxyseedgen/*.nbt (tree/structure templates), SeedGen's access transformer lines (SRG names) appended to META-INF/accesstransformer.cfg.
- Left out: all mixins (they patch upstream Voxy internals: render reach/far plane/coarse ring hooks), server seed sharing + network channel, real-chunk generation (RealChunks, server side), benches, config screens. The coarse-ring/render-reach code is compiled but its Voxy hooks are plain interfaces nothing is cast to, so extended-distance reach (extendedDistance=false by default) does not work.
- Client only: seed from the open single player world's level.dat (SeedSource; only the world folder path comes from the integrated server object, a read-only getter, nothing ticked/queued) or `/voxy seedgen seed <n>` (also multiplayer); worldgen data from the client's own resource packs (ClientWorldgen). The old IntegratedServer.submit path of SeedFill was replaced. Writes via Voxy's WorldUpdater like the importers.
- Use: `/voxy seedgen start [radius]|stop|status|seed <n>|forget`, Noviux page group "SeedGen" (start/stop tick, radius slider, keep-filling tick). LOD level choice uses VoxyConfig.baseSubDivisionSize() instead of upstream's subDivisionSize. Output of the decompiler needed ~50 hand fixes (generics, shadowed variables); logic otherwise untouched, unverified at runtime.
- Check in game first: /voxy seedgen start 64 in a small area: log line "Voxy SeedGen fill started", no errors from ClientWorldgen (reads data packs / mods), LODs appear in unexplored terrain and look right vs real terrain, performance/threads.
- 2026-11-15 Better Clouds now reach the full LOD distance (BetterClouds.java rings): ring 0 out to 2560 blocks as before, further rings double radius, cube size and grid spacing (up to 3 rings, 8192 blocks), one BcGenerator per ring, per-ring MV/origin/u_size_scale uniforms (betterclouds_coverage.vsh), BcGenerator.Config.innerDistance skips the inner ring. The range slider was removed (distance = LOD distance, 768-8192). Build ../voxy-forge-clouds-build.jar (installed in af9-lod-test). Autotest: 0 GL errors, range 3200 (2 rings) in the test; clouds cost 0.0-0.4 ms/frame (cl-on vs cl-off). Not looked at in game.
- 2026-11-15 draw-count experiment: inflating the opaque maxDrawCount to 400k slots changes nothing (193 vs 194 fps), so the LOD draw is not slot bound. Switches: -Dnoviux.lab.maxDraw=1|2, -Dnoviux.lab.noClouds=true.

## 2026-11-28 join/spawn chunks got no LODs (Starlight)
- Cause: Starlight removes both vanilla light engines, so LevelLightEngine.getDebugSectionType answers EMPTY for every section. VoxelIngestService only accepted a chunk once that reported LIGHT_AND_DATA, so no loaded/unloaded chunk was ever recorded (client and LOD server). Only block-removal rawIngest (single sections) and SeedGen fills wrote LODs. Visible in the logs as pendingIngest staying at about loadedChunks.
- Fix: common/world/service/ChunkLight (Starlight: readiness = sky light data present, block light in skyless dimensions; open-sky sections without data are filled from above) and IngestRetryQueue (a loaded chunk waits until recorded or unloaded, never given up).
- Log lines: `noviux ingest: every chunk received since entering the world is recorded, received=.. recorded=..`, a warning if chunks wait over 30 s, and received/recorded/pendingIngest/unloadedUnrecorded in `voxy stats`.
- Not covered: LodServer's record-on-unload under Starlight may find the chunk already gone (the load/save records still happen).

## 2026-11-28 holes in SeedGen LODs on servers
- Cause: SeedFill left the whole (2*viewDistance+1)^2 square around the player to real chunks and marked the tile written. The server sends a rounded area (view distance 8: 313 chunks, 277 of the 289 in the square), so the corners never got any LOD; a moving player left more of them behind.
- Fix: only chunks the client holds (ReceivedChunks) are left out; chunks arriving while a tile is written are recorded again. A chunk unloaded before its Starlight light arrived is recorded with open sky filled in.
- Fills saved earlier keep their holes (tiles count as written): delete the world's LOD store to redo them.
- Multiplayer: the dedicated server needs the Noviux jar too (LOD sync and seed sharing run there).
