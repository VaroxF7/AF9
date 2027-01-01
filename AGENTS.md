# AGENTS.md

Guidelines for AI coding agents working in `VaroxF7/AF9`.

## 1. Git & Pull Request Workflow
1. **Always use feature branches and Pull Requests** — never commit changes directly to `main`.
2. **Attach user-provided issue screenshots to PRs**:
   - Whenever the user provides an image/screenshot in chat showing the bug or visual issue, copy it into `docs/pr-images/<branch-or-issue-slug>.<ext>` on the PR branch and embed it in the PR body (e.g., `![Issue screenshot](docs/pr-images/<file>)`).
3. **Check for merge conflicts before pushing/merging**:
   - Fetch/rebase or test-merge against `origin/main` before pushing.
   - **If no conflicts**: push the branch, create the PR, review the diff, and squash-merge it into `main` (then sync local `main` and delete the merged branch).
   - **If conflicts exist**: **stop and ask the user for input** before resolving or force-pushing, then fix according to their decision.

## 2. Build & Verification Rules
- **Always build & run tests before committing Java mod changes**:
  - For **Ashfall 26.4.1 NeoForge** subprojects (`ashfall-terrain/`, `ashfall-seasons/`, `ashfall-space/`, `ashfall-quests/`, `ashfall-lod/`, `ashfall-upscale/`, and Wave-2 `ashfall-core/`, `ashfall-gtceu/`): run `.\gradlew.bat test` / `.\gradlew.bat build --no-daemon` inside the modified subproject.
  - For **legacy 1.20.1 Forge** subprojects (`novigen/`, `noviux/`, `af9-core/`, `gtceu-fork/`): run `.\gradlew.bat build --no-daemon` in the modified subproject.
  - Never report a build or test as passing unless it was executed after the final edit.
- **Auto-deploy built jars to the active CurseForge test instance**:
  - Copy the newly built mod `.jar` from `build/libs/` into the active CurseForge instance's `mods/` folder (e.g., `C:\Users\mihae\curseforge\minecraft\Instances\Noviux LOD Test\mods\` or `Novigen 1.20.1\mods\`) and remove the superseded older jar of the same mod to avoid duplicates.
- **Crash & error diagnostics**:
  - When the user reports a crash or modpack error, immediately inspect the instance's `logs/latest.log` and newest file in `crash-reports/`.

## 3. Build Environment (Windows)
### Ashfall 26.4.1 NeoForge (Primary Migration Target)
- **Single source of truth**: `brand.properties` (brand tokens & mod IDs) and `gradle/libs.versions.toml` (verified coordinates; see `docs/mc26.4-toolchain-report.md`).
- **Pinned toolchain**: Minecraft `26.4.1` (`[26.4,26.5)`), NeoForge `26.4.1.7-beta` (FML `13.0.5`, `loaderVersion = "[13,)"`), ModDevGradle `net.neoforged.moddev` `2.0.152`, Gradle Wrapper `9.9.4`, Java `25`, LWJGL `3.4.3`.
- **JDK 25 Toolchain**: Auto-provisioned without elevation by `org.gradle.toolchains.foojay-resolver-convention` `1.0.0` in `settings.gradle` (downloads Eclipse Temurin 25 into `%USERPROFILE%\.gradle\jdks\`). For optional system-wide install (requires UAC): `winget install --id EclipseAdoptium.Temurin.25.JDK -e`.
- **MC 26.4.1 LWJGL rule**: Vanilla MC `26.4.1` already ships `org.lwjgl:*:3.4.3-mojang` (`lwjgl-vulkan`, `lwjgl-vma`, `lwjgl-shaderc`, `lwjgl-spvc`, `lwjgl-sdl`) at runtime. Do **not** jar-in-jar bundle LWJGL; use Maven Central `3.4.3` only for `compileOnly`/`testImplementation`.
- **Unobfuscated NeoForge rules**: Use `META-INF/neoforge.mods.toml`, Mojang unobfuscated names, zero legacy Forge `mods.toml`, zero SRG names, and zero mixin refmaps.

### Legacy 1.20.1 Forge Subprojects
- **JDK 17 (`JAVA_HOME`)**: `C:\Program Files\Eclipse Adoptium\jdk-17.0.21.9-hotspot`
- **Java 21 Toolchain (required by NeoGradle `createMinecraftArtifacts` in `noviux/`)**:
  - Pass `-Porg.gradle.java.installations.paths=C:\Users\mihae\curseforge\minecraft\Install\runtime\java-runtime-delta\windows-x64\java-runtime-delta`
- **`noviux/` `compileOnly` overrides** (when building outside the default relative paths):
  - Pass `-PembeddiumJar="<instance>\mods\embeddium-0.3.31+mc1.20.1.jar"` and `-PneovisJar="<instance>\mods\neovis-mc1.20.1-1.8.0.1-neovis.2.jar"`.

## 4. Subprojects & Restrictions
### Ashfall 26.4.1 NeoForge Subprojects (`com.ashfall.*`)
- `ashfall-terrain/` (`ashfall_terrain`, display name "Terra") — Worldgen, a 1:1 port of the 1.20.1 `novigen` (no Hydrology: removed on 2026-12-31; never copy ARR Streams Reflowing code). Dynamic Trees, Dynamic Trees Plus and the BOP add-on come from `ports/` (run `publishToMavenLocal` there, then build with `-Pwith_dynamic_trees`).
- `ashfall-seasons/` (`ashfall_seasons`) — Standalone data-driven seasons addon/plugin.
- `ashfall-space/` (`ashfall_space`) — Space mod of our own: rockets, planets, oxygen. Code, art and names are original; its textures come from `tools/textures/space/` (16x16, vanilla style).
- `ashfall-quests/` (`ashfall_quests`) — Clean-room quests & teams (**clean-room rule**: never copy ARR FTB Quests/Teams code).
- `ashfall-lod/` (`ashfall_lod`) — Clean-room native Vulkan 1.2+ LOD engine (**clean-room rule**: never copy ARR code or shaders from `noviux/` / Voxy / SeedGen).
- `ashfall-upscale/` (`ashfall_upscale`) — Unified Vulkan FSR 3.1/4 + DLSS SR upscaler HAL via Java 25 FFM.
- `ashfall-core/` (`ashfall`, planned Wave 2) & `ashfall-gtceu/` (`ashfall_gtceu`, planned Wave 2) — Ports of `af9-core` and `gtceu-fork`.

### Legacy 1.20.1 Forge Subprojects
- `novigen/` — Novigen, the 1.20.1 pack's terrain generator (1.20.1 Forge; derived from GT:NH 2.9 Realistic World Gen 2). Formerly called RWG2/rwg2.
- `noviux/` — Voxy + SeedGen Forge 1.20.1 port (**private repo only**: see `noviux/README-PRIVATE-ONLY.md`; do not copy or redistribute `noviux/` source into public repositories or into `ashfall-lod/`).
- `af9-core/` — Legacy 1.20.1 core modpack mod.
- `gtceu-fork/` — Legacy 1.20.1 GregTech CEu fork.

## 5. Project knowledge vault (Obsidian)
- Project knowledge lives in the Obsidian vault at `/mnt/project-files/obsidian-vault/` (shared project folder, not in this repo). Copy on Janne's PC: `C:\Users\Arnik\Documents\GitHub\AF9-Vault`.
- At the start of a task, read `00-Home/Home.md` and `04-Open/Open items.md`, then only the notes in `03-Notes/` (find them via `00-Home/All notes.md` or the area maps in `02-Areas/`) that bear on the task. Do not reread old threads.
- Before the final reply, update or add the note for what you changed (one note per subject, `[[wikilinks]]`, front matter with `name` and `description`), link it in `All notes.md` and the area map, update `Open items.md`, and append Janne's decisions to `01-Rules/Decisions.md`.
- Re-read a vault file right before editing it (other threads write there too); only append to Open items and Decisions.
- If this session has Janne's device linked, refresh the PC copy at the end (zip the vault, `device_commit_files` it, unzip into `$HOME/mnt/GitHub/AF9-Vault` with `device_bash`) and say so; if not, say the PC copy is stale.
