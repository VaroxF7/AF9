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
  - Run `.\gradlew.bat build --no-daemon` in the modified subproject (`novigen/`, `noviux/`, `af9-core/`, `gtceu-fork/`).
  - Never report a build or test as passing unless it was executed after the final edit.
- **Auto-deploy built jars to the active CurseForge test instance**:
  - Copy the newly built mod `.jar` from `build/libs/` into the active CurseForge instance's `mods/` folder (e.g., `C:\Users\mihae\curseforge\minecraft\Instances\Noviux LOD Test\mods\` or `Novigen 1.20.1\mods\`) and remove the superseded older jar of the same mod to avoid duplicates.
- **Crash & error diagnostics**:
  - When the user reports a crash or modpack error, immediately inspect the instance's `logs/latest.log` and newest file in `crash-reports/`.

## 3. Build Environment (Windows)
- **JDK 17 (`JAVA_HOME`)**: `C:\Program Files\Eclipse Adoptium\jdk-17.0.21.9-hotspot`
- **Java 21 Toolchain (required by NeoGradle `createMinecraftArtifacts` in `noviux/`)**:
  - Pass `-Porg.gradle.java.installations.paths=C:\Users\mihae\curseforge\minecraft\Install\runtime\java-runtime-delta\windows-x64\java-runtime-delta`
- **`noviux/` `compileOnly` overrides** (when building outside the default relative paths):
  - Pass `-PembeddiumJar="<instance>\mods\embeddium-0.3.31+mc1.20.1.jar"` and `-PneovisJar="<instance>\mods\neovis-mc1.20.1-1.8.0.1-neovis.2.jar"`.

## 4. Subprojects & Restrictions
- `novigen/` — Novigen, the pack's only terrain generator (1.20.1 Forge; derived from GT:NH 2.9 Realistic World Gen 2). Formerly called RWG2/rwg2.
- `noviux/` — Voxy + SeedGen Forge 1.20.1 port (**private repo only**: see `noviux/README-PRIVATE-ONLY.md`; do not copy or redistribute `noviux/` source into public repositories).
- `af9-core/` — Core modpack mod.
- `gtceu-fork/` — GregTech CEu fork.
