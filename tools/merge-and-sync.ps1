#requires -Version 7
<#
.SYNOPSIS  One command: merge Janne's open PRs, build + test the result, then sync it into a game instance.

.DESCRIPTION
  Replaces the hand-run "merge the open PRs and sync" round. Run it on the PC, in a normal PowerShell 7 window, with the game closed:

      pwsh tools/merge-and-sync.ps1                  # the whole round
      pwsh tools/merge-and-sync.ps1 -DryRun          # same checks and builds, but nothing is merged and the instance is not touched
      pwsh tools/merge-and-sync.ps1 -Pr 391,392      # only these PRs

  Steps (it stops at the first one that fails and says why):
    1. Refuses to run while Minecraft (a java/javaw with the game's launcher on its command line) is running. It never closes
       or kills anything: close the game yourself and run it again.
    2. Lists your open, non-draft PRs against main (gh pr list --author @me).
    3. In a THROWAWAY git worktree (your own working copy and its uncommitted edits are never touched) it merges the PR heads on top of
       origin/main. A PR that does not merge cleanly is left out and reported (resolve it by hand, as AGENTS.md says).
    4. Builds and tests that exact tree: novigen, noviux (with the fresh Novigen jar, embeddium + neovis from the instance) and af9-core
       (which builds the GTCEu fork when needed). `gradlew build` runs each project's tests.
       Tests or build red: STOP. Nothing is merged on GitHub, nothing is synced; the failing tests are printed.
    5. Squash-merges the PRs on GitHub in number order, each pinned to the tested head SHA (a PR that moved since the test is refused by GitHub).
       If main then differs from the tested tree (somebody else pushed), main is built and tested again first.
    6. Runs tools/sync-instance.ps1 (kubejs + config; your FTB quest edits are kept, see that script), then installs the jars
       (Novigen, Noviux, AF9-Core, AF9-Flavoured-Gtceu) into <instance>\mods. Replaced jars and files are moved/copied into the backup folder
       <instance>\af9_sync_backup_<tag>. Jar versions are checked (no "local" versions; af9-core and the fork match main).
    7. Prints a report (also saved as REPORT.txt in the backup folder): merged PRs, test counts, jar versions, quest status, and which
       config files of yours were overwritten (edited in game vs. just an older repo version).

  -DryRun does steps 1-4 for real (it builds and tests) and shows what 5-6 WOULD do: the sync runs against a scratch COPY of the
  instance's kubejs/config, so the overwrite list is the real one.

  The game is never launched. No GitHub Actions are used.

.PARAMETER Instance        CurseForge instance to sync (default: "Noviux LOD Test (1)").
.PARAMETER Repo            The af9 checkout to take the git history from (default: the one this script is in). Used read-only apart from worktree metadata.
.PARAMETER Pr              Only these PR numbers (default: all your open non-draft PRs against main).
.PARAMETER ExcludePr       Leave these PR numbers out.
.PARAMETER JavaInstallations  Folder(s) with a JDK 21 for Gradle's toolchain (default: the CurseForge java-runtime-delta if it exists).
.PARAMETER SkipBuild       Only with -DryRun: skip gradle (test of the script itself). Nothing built is reported as tested.
.PARAMETER KeepWorktree    Do not remove the temporary worktree at the end.
#>
[CmdletBinding()]
param(
    [string] $Instance = (Join-Path $HOME 'curseforge\minecraft\Instances\Noviux LOD Test (1)'),
    [string] $Repo,
    [int[]]  $Pr,
    [int[]]  $ExcludePr = @(),
    [string] $Author = '@me',
    [string] $Base = 'main',
    [string] $WorkRoot = (Join-Path $HOME 'af9-merge-sync'),
    [string[]] $JavaInstallations,
    [switch] $DryRun,
    [switch] $SkipBuild,
    [switch] $KeepWorktree
)
$ErrorActionPreference = 'Stop'
if ($SkipBuild -and -not $DryRun) { throw '-SkipBuild is only allowed with -DryRun (nothing may be merged or synced untested).' }
if (-not $Repo) { $Repo = Split-Path (Split-Path $MyInvocation.MyCommand.Path -Parent) -Parent }
$Repo = (Resolve-Path $Repo).Path
$stamp = Get-Date -Format 'yyyyMMdd_HHmmss'
$report = New-Object System.Collections.Generic.List[string]
$mods = Join-Path $Instance 'mods'

function Say([string] $text = '') { Write-Host $text; $report.Add($text) }
function Step([string] $text) { Say ''; Say ("[{0:HH:mm:ss}] {1}" -f (Get-Date), $text) }
function Fail([string] $text, [int] $code = 1) {
    Say ''; Say "STOPPED: $text"
    Say 'Nothing further was done.'
    if ($script:wt -and -not $script:KeepOnFail -and (Test-Path $script:wt)) { & git -C $Repo worktree remove --force $script:wt 2>&1 | Out-Null }
    exit $code
}
function RunG { param([string] $Dir) $o = & git -C $Dir -c user.name=AF9 -c user.email=af9@localhost @args 2>&1; if ($LASTEXITCODE -ne 0) { throw "git $($args -join ' ') failed: $o" }; $o }
function TryG { param([string] $Dir) $o = & git -C $Dir -c user.name=AF9 -c user.email=af9@localhost @args 2>&1; [pscustomobject]@{ Code = $LASTEXITCODE; Out = $o } }

# ---------- the game must not be running ----------
function Get-JavaProcesses {
    if ($IsWindows) {
        Get-CimInstance Win32_Process -Filter "Name='javaw.exe' or Name='java.exe'" | ForEach-Object { [pscustomobject]@{ Id = $_.ProcessId; Cmd = [string]$_.CommandLine } }
    } else {
        & ps -eo 'pid=,args=' | ForEach-Object { if ($_ -match '^\s*(\d+)\s+(.*)$') { $id = [int]$Matches[1]; $cmd = $Matches[2]; if ($cmd -match '(^|/)javaw?(\s|$)') { [pscustomobject]@{ Id = $id; Cmd = $cmd } } } }
    }
}
function Assert-GameClosed([string] $when) {
    $game = @(Get-JavaProcesses | Where-Object { $_.Cmd -match 'bootstraplauncher|BootstrapLauncher|--gameDir|net\.minecraft\.client|net\.minecraft\.server' -and $_.Cmd -notmatch 'GradleWrapperMain|gradle-launcher' })
    if ($game) {
        $where = $game | ForEach-Object { if ($_.Cmd -match '--gameDir\s+"?([^"]+?)"?(\s+--|$)') { $Matches[1] } else { "pid $($_.Id)" } }
        Fail ("Minecraft is running ($when): $($where -join '; '). Close it yourself, then run this again. I never close a game.") 2
    }
}
function Get-OtherBuilds { @(Get-JavaProcesses | Where-Object { $_.Cmd -match 'GradleWrapperMain|gradle-launcher|GradleDaemon|GradleWorkerMain' }) }

# ---------- preflight ----------
Step "Preflight ($(if ($DryRun) { 'DRY RUN: nothing will be merged or synced' } else { 'real run' }))"
foreach ($tool in 'git', 'gh') { if (-not (Get-Command $tool -ErrorAction SilentlyContinue)) { Fail "$tool is not installed or not on PATH." 2 } }
Assert-GameClosed 'before start'
$null = & gh auth status 2>&1
if ($LASTEXITCODE -ne 0) { Fail "GitHub CLI is not logged in. Open a terminal, run:  gh auth login   (choose GitHub.com, HTTPS, log in with the browser), then start this again." 2 }
$busy = Get-OtherBuilds
if ($busy) { Say "WARNING: $($busy.Count) other Gradle/Java build process(es) are running (another round or a benchmark?). Builds here use --no-daemon in their own folder, but timings or a measurement of theirs may be disturbed." }
if (-not (Test-Path $mods) -and -not $DryRun) { Fail "Instance has no mods folder: $mods" 2 }
if (-not (Test-Path $mods)) { Say "NOTE: $mods does not exist (dry run goes on without jars to compare)." }
if (-not $JavaInstallations) {
    $delta = Join-Path $HOME 'curseforge\minecraft\Install\runtime\java-runtime-delta\windows-x64\java-runtime-delta'
    if (Test-Path $delta) { $JavaInstallations = @($delta) }
}
Push-Location $Repo
try { $slug = (& gh repo view --json nameWithOwner -q .nameWithOwner 2>&1 | Select-Object -Last 1) } finally { Pop-Location }
if ($LASTEXITCODE -ne 0 -or $slug -notmatch '^[\w.-]+/[\w.-]+$') { Fail "gh cannot read the repository (is it logged in? run: gh auth login). Output: $slug" 2 }
Say "Repository $slug, base $Base, instance $Instance"

# ---------- open PRs ----------
Step "Open PRs of $Author"
$json = & gh pr list -R $slug --author $Author --state open --limit 100 --json 'number,title,headRefName,headRefOid,isDraft,baseRefName,url'
if ($LASTEXITCODE -ne 0) { Fail 'gh pr list failed.' 2 }
$all = @($json | ConvertFrom-Json | Sort-Object number)
$selected = @(); $skipped = @()
foreach ($p in $all) {
    $why = $null
    if ($p.isDraft) { $why = 'draft' }
    elseif ($p.baseRefName -ne $Base) { $why = "targets $($p.baseRefName), not $Base" }
    elseif ($ExcludePr -contains $p.number) { $why = 'excluded (-ExcludePr)' }
    elseif ($Pr -and ($Pr -notcontains $p.number)) { $why = 'not in -Pr' }
    if ($why) { $skipped += [pscustomobject]@{ Number = $p.number; Title = $p.title; Why = $why } } else { $selected += $p }
}
foreach ($p in $selected) { Say ("  #{0} {1}  ({2})" -f $p.number, $p.title, $p.headRefName) }
foreach ($s in $skipped) { Say ("  skipped #{0} {1}: {2}" -f $s.Number, $s.Title, $s.Why) }
if (-not $selected) { Say '  no PR to merge: building and syncing the current main.' }

# ---------- throwaway worktree with main + the PR heads ----------
Step "Fetching and merging the PR heads into a temporary worktree"
RunG $Repo fetch --quiet origin $Base | Out-Null
$baseSha = (RunG $Repo rev-parse "origin/$Base").Trim()
$script:wt = $wt = Join-Path $WorkRoot "run-$stamp"
New-Item -ItemType Directory -Force $WorkRoot | Out-Null
RunG $Repo worktree add --quiet --detach $wt $baseSha | Out-Null
$merged = @(); $conflicted = @(); $heads = @{}
foreach ($p in $selected) {
    RunG $Repo fetch --quiet origin "+refs/pull/$($p.number)/head:refs/af9-mas/pr$($p.number)" | Out-Null
    $sha = (RunG $Repo rev-parse "refs/af9-mas/pr$($p.number)").Trim()
    if ($sha -ne $p.headRefOid) { Say "  #$($p.number): head moved while listing ($($p.headRefOid.Substring(0,8)) -> $($sha.Substring(0,8))); using the newest."; }
    $r = TryG $wt merge --no-ff --no-edit -m "Merge PR #$($p.number)" $sha
    if ($r.Code -ne 0) {
        TryG $wt merge --abort | Out-Null
        $conflicted += $p; Say "  #$($p.number) $($p.title): CONFLICT with main or the PRs before it, left out. Rebase/merge it by hand."
    } else { $merged += $p; $heads[$p.number] = $sha; Say "  #$($p.number) merges cleanly (head $($sha.Substring(0,8)))" }
}
if ($selected -and -not $merged) { Fail 'none of the PRs merges cleanly, nothing to test.' }

# ---------- build + test ----------
function Get-JarIn([string] $dir, [string] $pattern, [datetime] $since) {
    Get-ChildItem $dir -Filter $pattern -File -ErrorAction SilentlyContinue |
        Where-Object { $_.Name -notmatch '-(sources|javadoc|dev|slim|api)\.jar$' -and $_.LastWriteTime -ge $since } |
        Sort-Object LastWriteTime -Descending | Select-Object -First 1
}
function Get-TestCounts([string] $dir) {
    $c = [pscustomobject]@{ Tests = 0; Failures = 0; Errors = 0; Skipped = 0; Failed = @() }
    $res = Join-Path $dir 'build\test-results'
    if (-not (Test-Path $res)) { return $c }
    foreach ($f in Get-ChildItem $res -Recurse -Filter 'TEST-*.xml') {
        $x = [xml](Get-Content $f.FullName -Raw)
        $s = $x.testsuite
        $c.Tests += [int]$s.tests; $c.Failures += [int]$s.failures; $c.Errors += [int]$s.errors; $c.Skipped += [int]$s.skipped
        foreach ($t in $s.testcase) { if ($null -ne $t.failure -or $null -ne $t.error) { $c.Failed += "$($t.classname).$($t.name)" } }
    }
    $c
}
$gradlewName = if ($IsWindows) { 'gradlew.bat' } else { 'gradlew' }
$logDir = Join-Path $WorkRoot "logs-$stamp"; New-Item -ItemType Directory -Force $logDir | Out-Null

function Invoke-Gradle([string] $project, [string[]] $extra) {
    $dir = Join-Path $script:buildTree $project
    Remove-Item (Join-Path $dir 'build\test-results') -Recurse -Force -ErrorAction SilentlyContinue
    $args2 = @('build', '--no-daemon', '--console=plain') + $extra
    if ($JavaInstallations) { $args2 += "-Porg.gradle.java.installations.paths=$($JavaInstallations -join ',')" }
    $log = Join-Path $logDir "$project-$($script:buildName).log"
    Say ("  {0}: gradlew build (log: {1}) ..." -f $project, $log)
    $started = Get-Date
    # the wrapper by its full path: PowerShell does not run a program from the current folder by its bare name
    $wrapper = Join-Path $dir $gradlewName
    if (-not (Test-Path $wrapper)) { Fail "$wrapper does not exist (is $project part of this checkout?)." }
    Push-Location $dir
    try { & $wrapper @args2 *> $log; $code = $LASTEXITCODE } finally { Pop-Location }
    $counts = Get-TestCounts $dir
    $res = [pscustomobject]@{ Project = $project; Code = $code; Counts = $counts; Started = $started; Log = $log; Seconds = [int]((Get-Date) - $started).TotalSeconds }
    $verdict = if ($code -eq 0) { 'OK' } else { 'FAILED' }
    Say ("  {0}: {1} in {2}s, tests {3}, failures {4}, errors {5}, skipped {6}" -f $project, $verdict, $res.Seconds, $counts.Tests, $counts.Failures, $counts.Errors, $counts.Skipped)
    $res
}

$script:buildTree = $wt; $script:buildName = 'candidate'
$jars = @{}      # name -> FileInfo
$builds = @()
function Build-All([string] $tree, [string] $name) {
    $script:buildTree = $tree; $script:buildName = $name; $script:builds = @(); $script:jars = @{}
    if ($SkipBuild) { Say '  -SkipBuild: nothing is built or tested (script test only).'; return $true }
    $emb = Get-ChildItem $mods -Filter 'embeddium-*.jar' -ErrorAction SilentlyContinue | Sort-Object LastWriteTime -Descending | Select-Object -First 1
    $neo = Get-ChildItem $mods -Filter 'neovis-*.jar' -ErrorAction SilentlyContinue | Sort-Object LastWriteTime -Descending | Select-Object -First 1
    if (-not $emb -or -not $neo) { Fail "noviux needs embeddium-*.jar and neovis-*.jar in $mods (compileOnly) and did not find both." 2 }
    $ok = $true
    $t0 = Get-Date
    $b = Invoke-Gradle 'novigen' @(); $script:builds += $b
    $jars['novigen'] = Get-JarIn (Join-Path $tree 'novigen\build\libs') 'Novigen-*.jar' $b.Started
    if ($b.Code -ne 0) { $ok = $false } elseif (-not $jars['novigen']) { Fail 'novigen built but no Novigen-*.jar was produced.' }
    if ($ok) {
        $b = Invoke-Gradle 'noviux' @("-PembeddiumJar=$($emb.FullName)", "-PneovisJar=$($neo.FullName)", "-PnovigenJar=$($jars['novigen'].FullName)"); $script:builds += $b
        $jars['noviux'] = Get-JarIn (Join-Path $tree 'noviux\build\libs') 'Noviux-Beta-*.jar' $b.Started
        if ($b.Code -ne 0) { $ok = $false } elseif (-not $jars['noviux']) { Fail 'noviux built but no Noviux-Beta-*.jar was produced.' }
    }
    if ($ok) {
        $b = Invoke-Gradle 'af9-core' @(); $script:builds += $b
        $jars['af9-core'] = Get-JarIn (Join-Path $tree 'af9-core\build\libs') 'AF9-Core-*.jar' $b.Started
        if ($b.Code -ne 0) { $ok = $false } elseif (-not $jars['af9-core']) { Fail 'af9-core built but no AF9-Core-*.jar was produced.' }
    }
    if ($ok) {
        $forkVer = ((Get-Content (Join-Path $tree 'af9-core\gradle.properties')) -match '^gtceu_fork_version=').Split('=')[1].Trim()
        $dist = Join-Path $tree "gtceu-fork\dist\AF9-Flavoured-Gtceu-$forkVer.jar"
        if (-not (Test-Path $dist)) {
            $m2 = Get-ChildItem (Join-Path $HOME '.m2\repository') -Recurse -Filter "gtceu-1.20.1-$forkVer.jar" -ErrorAction SilentlyContinue | Select-Object -First 1
            if (-not $m2) { Fail "GTCEu fork ${forkVer}: neither gtceu-fork\dist nor mavenLocal holds its jar." }
            New-Item -ItemType Directory -Force (Split-Path $dist) | Out-Null; Copy-Item $m2.FullName $dist
        }
        $jars['fork'] = Get-Item $dist
    }
    if (-not $ok) {
        $bad = $script:builds | Where-Object { $_.Code -ne 0 } | Select-Object -First 1
        Say ''; Say "RED: $($bad.Project) failed. Log: $($bad.Log)"
        if ($bad.Counts.Failed.Count) { Say 'Failing tests:'; $bad.Counts.Failed | Select-Object -First 30 | ForEach-Object { Say "  $_" } }
        else {
            Say 'Build errors (from the log):'
            Get-Content $bad.Log | Where-Object { $_ -match 'error:|What went wrong|FAILED|Execution failed' } | Select-Object -First 25 | ForEach-Object { Say "  $_" }
        }
    }
    return $ok
}

Step 'Build + test of the merged tree'
$ok = Build-All $wt 'candidate'
if (-not $ok) { $script:KeepOnFail = $true; Say "The worktree is kept for a look: $wt"; Fail 'tests/build failed, so nothing was merged and nothing was synced.' }
$testedTree = (RunG $wt rev-parse 'HEAD^{tree}').Trim()
$testSummary = $builds

# ---------- merge on GitHub ----------
$mergedOnGitHub = @()
if ($DryRun) {
    Step 'DRY RUN: would squash-merge on GitHub, in this order:'
    foreach ($p in $merged) { Say "  #$($p.number) $($p.title) @ $($heads[$p.number].Substring(0,8))" }
    $finalTree = $wt; $finalSha = (RunG $wt rev-parse HEAD).Trim()
} else {
    Step 'Squash-merging on GitHub (pinned to the tested head)'
    foreach ($p in $merged) {
        $out = & gh api -X PUT "repos/$slug/pulls/$($p.number)/merge" -f merge_method=squash -f "sha=$($heads[$p.number])" 2>&1
        if ($LASTEXITCODE -ne 0) {
            $done = if ($mergedOnGitHub) { 'Already merged: ' + (($mergedOnGitHub | ForEach-Object { "#$($_.number)" }) -join ', ') + '. ' } else { '' }
            Fail "GitHub refused to merge #$($p.number) ($out). ${done}Main changed only for those; nothing was synced."
        }
        $mergedOnGitHub += $p; Say "  merged #$($p.number) $($p.title)"
    }
    RunG $Repo fetch --quiet origin $Base | Out-Null
    $finalSha = (RunG $Repo rev-parse "origin/$Base").Trim()
    $mainTree = (RunG $Repo rev-parse "$finalSha^{tree}").Trim()
    if ($mainTree -eq $testedTree) {
        Say "  main is $($finalSha.Substring(0,8)) and its tree is exactly the one that was tested."
        $finalTree = $wt
    } else {
        Say "  main ($($finalSha.Substring(0,8))) differs from the tested tree (someone else pushed): building and testing main itself."
        RunG $wt reset --hard --quiet $finalSha | Out-Null
        $ok = Build-All $wt 'main'
        if (-not $ok) { $script:KeepOnFail = $true; Say "The worktree is kept for a look: $wt"; Fail "main $($finalSha.Substring(0,8)) is RED after the merge. Merged PRs stay merged; nothing was synced." }
        $testSummary = $builds; $finalTree = $wt
    }
}
# the commit the jars / config come from (worktree files = main's tree in a real run)
if (-not $DryRun) { RunG $wt reset --hard --quiet $finalSha | Out-Null }
$shortSha = $finalSha.Substring(0, 8)
$tag = "${stamp}_$shortSha"
$backup = Join-Path $Instance "af9_sync_backup_$tag"

# ---------- jars ----------
function Get-ModsTomlVersion([string] $jar) {
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $z = [IO.Compression.ZipFile]::OpenRead($jar)
    try {
        $e = $z.GetEntry('META-INF/mods.toml')
        if (-not $e) { return $null }
        $r = New-Object IO.StreamReader($e.Open()); $t = $r.ReadToEnd(); $r.Dispose()
        if ($t -match '(?m)^\s*version\s*=\s*"([^"]*)"') { return $Matches[1] }
    } finally { $z.Dispose() }
    $null
}
$jarPlan = @()
if ($SkipBuild) { Say ''; Say 'Jars: skipped (-SkipBuild).' }
else {
    Step 'Jars to install'
    $core = (Get-Content (Join-Path $wt 'af9-core\gradle.properties') | Where-Object { $_ -match '^mod_version=' }) -replace '^mod_version=', ''
    $forkVer = ((Get-Content (Join-Path $wt 'af9-core\gradle.properties')) -match '^gtceu_fork_version=').Split('=')[1].Trim()
    # main's committed version: the jar task bumps gradle.properties AFTER naming the jar, so the jar carries this one
    $coreCommitted = ((RunG $wt show "$finalSha`:af9-core/gradle.properties") -split "`n" | Where-Object { $_ -match '^mod_version=' }) -replace '^mod_version=', ''
    foreach ($spec in @(@('novigen', 'Novigen-*.jar'), @('noviux', 'Noviux-Beta-*.jar'), @('af9-core', 'AF9-Core-*.jar'), @('fork', 'AF9-Flavoured-Gtceu-*.jar'))) {
        $j = $jars[$spec[0]]
        $ver = Get-ModsTomlVersion $j.FullName
        if ($ver -match 'local|\$\{') { Fail "$($j.Name): mods.toml version '$ver' is not a valid Forge version (no 'local' or unexpanded variables allowed)." }
        $old = @(Get-ChildItem $mods -Filter $spec[1] -File -ErrorAction SilentlyContinue)
        $same = $old | Where-Object { $_.Name -eq $j.Name -and (Get-FileHash $_.FullName).Hash -eq (Get-FileHash $j.FullName).Hash }
        $jarPlan += [pscustomobject]@{ Key = $spec[0]; New = $j; Version = $ver; Old = $old; Same = [bool]$same }
        Say ("  {0}: {1} (mods.toml {2}) replaces {3}{4}" -f $spec[0], $j.Name, $ver, $(if ($old) { ($old.Name -join ', ') } else { 'nothing' }), $(if ($same) { '  [identical, unchanged]' } else { '' }))
    }
    $corePlan = $jarPlan | Where-Object Key -eq 'af9-core'
    if ($corePlan.New.Name -notmatch [regex]::Escape($coreCommitted)) { Fail "AF9-Core jar $($corePlan.New.Name) does not carry main's mod_version $coreCommitted." }
    $forkPlan = $jarPlan | Where-Object Key -eq 'fork'
    if ($forkPlan.New.Name -notmatch [regex]::Escape($forkVer)) { Fail "fork jar $($forkPlan.New.Name) does not match gtceu_fork_version $forkVer." }
}

# ---------- sync (real, or against a scratch copy in a dry run) ----------
function Get-RelFiles([string] $root) { Get-ChildItem $root -Recurse -File | ForEach-Object { $_.FullName.Substring($root.Length + 1) } }
function Invoke-Sync([string] $target, [string] $bak) {
    # remember what the instance's non-quest files were at the last sync, to tell game edits from old repo versions
    $statePath = Join-Path $target 'af9_merge_sync_state.json'
    $old = @{}
    if (Test-Path $statePath) { (Get-Content $statePath -Raw | ConvertFrom-Json).files.PSObject.Properties | ForEach-Object { $old[$_.Name] = $_.Value } }
    $syncScript = Join-Path $wt 'tools\sync-instance.ps1'
    $lines = & $syncScript -Instance $target -Repo $wt -Tag "$tag" *>&1 | ForEach-Object { "$_" }
    $syncBackup = Join-Path $target "af9_sync_backup_$tag"
    $result = [pscustomobject]@{ Output = $lines; Backup = $syncBackup; Edited = @(); Outdated = @(); Unknown = @(); Moved = @(); FirstRun = ($old.Count -eq 0) }
    if (Test-Path $syncBackup) {
        foreach ($rel in Get-RelFiles $syncBackup) {
            if ($rel -like 'removed-from-repo*') { $result.Moved += $rel; continue }
            $h = (Get-FileHash (Join-Path $syncBackup $rel)).Hash
            if (-not $old.ContainsKey($rel)) { $result.Unknown += $rel }
            elseif ($old[$rel] -ne $h) { $result.Edited += $rel }
            else { $result.Outdated += $rel }
        }
    }
    # new state: hashes of the repo's non-quest files as just synced
    $files = @{}
    foreach ($dir in 'kubejs', 'config') {
        foreach ($f in Get-ChildItem (Join-Path $wt $dir) -Recurse -File) {
            $rel = $f.FullName.Substring($wt.Length + 1)
            if ($rel -like '*ftbquests*' -and $f.Extension -eq '.snbt') { continue }
            $t = Join-Path $target $rel
            if (Test-Path $t) { $files[$rel] = (Get-FileHash $t).Hash }
        }
    }
    @{ commit = $finalSha; time = (Get-Date -Format o); files = $files } | ConvertTo-Json -Depth 4 | Set-Content $statePath -Encoding utf8
    $result
}

if ($DryRun) {
    Step 'DRY RUN: simulating the sync on a scratch COPY of the instance (your instance is not touched)'
    $scratch = Join-Path $WorkRoot "scratch-$stamp"
    New-Item -ItemType Directory -Force $scratch | Out-Null
    foreach ($d in 'kubejs', 'config') { if (Test-Path (Join-Path $Instance $d)) { Copy-Item (Join-Path $Instance $d) (Join-Path $scratch $d) -Recurse } }
    foreach ($f in 'af9_sync_state.json', 'af9_merge_sync_state.json') { if (Test-Path (Join-Path $Instance $f)) { Copy-Item (Join-Path $Instance $f) $scratch } }
    $sync = Invoke-Sync $scratch $null
    $sync.Output | ForEach-Object { Say "  $_" }
} else {
    Assert-GameClosed 'right before the sync'
    Step "Sync into $Instance"
    $sync = Invoke-Sync $Instance $backup
    $sync.Output | ForEach-Object { Say "  $_" }
    New-Item -ItemType Directory -Force (Join-Path $backup 'mods') | Out-Null
    foreach ($p in $jarPlan) {
        if ($p.Same) { continue }
        foreach ($o in $p.Old) { Move-Item $o.FullName (Join-Path $backup "mods\$($o.Name)") -Force }
        Copy-Item $p.New.FullName (Join-Path $mods $p.New.Name) -Force
        if ((Get-FileHash (Join-Path $mods $p.New.Name)).Hash -ne (Get-FileHash $p.New.FullName).Hash) { Fail "copy of $($p.New.Name) into mods is not identical to the build." }
        Say "  installed $($p.New.Name) (old jars moved to $backup\mods)"
    }
}

# ---------- report ----------
Step 'REPORT'
Say ("Mode: {0}   commit: {1}" -f $(if ($DryRun) { 'DRY RUN (nothing merged, instance untouched)' } else { 'real' }), $shortSha)
Say ("PRs {0}: {1}" -f $(if ($DryRun) { 'that would be merged' } else { 'merged' }), $(if ($merged) { ($merged | ForEach-Object { "#$($_.number)" }) -join ', ' } else { 'none' }))
if ($conflicted) { Say ("PRs left out because of conflicts: " + (($conflicted | ForEach-Object { "#$($_.number)" }) -join ', ')) }
foreach ($s in $skipped) { Say ("PR #{0} not merged: {1}" -f $s.Number, $s.Why) }
if ($SkipBuild) { Say 'Tests: NOT RUN (-SkipBuild).' }
foreach ($b in $testSummary) { Say ("Tests {0}: {1} run, {2} failed, {3} errors, {4} skipped ({5}s)" -f $b.Project, $b.Counts.Tests, $b.Counts.Failures, $b.Counts.Errors, $b.Counts.Skipped, $b.Seconds) }
foreach ($p in $jarPlan) { Say ("Jar {0}: {1} (version {2}){3}" -f $p.Key, $p.New.Name, $p.Version, $(if ($p.Same) { ', identical to the installed one' } else { '' })) }
Say 'Your FTB quest edits: not overwritten (sync-instance.ps1 keeps them); see its lines above for kept/adopted/conflicting quest files.'
$conf = $sync.Edited
Say ("Config/kubejs files you EDITED IN GAME that {0} overwritten: {1}" -f $(if ($DryRun) { 'WOULD BE' } else { 'were' }), $(if ($conf) { $conf.Count } else { 'none' }))
$conf | ForEach-Object { Say "  $_" }
if ($sync.Outdated) { Say ("Replaced because the instance still had an older repo version (not your edit): {0}" -f $sync.Outdated.Count); $sync.Outdated | ForEach-Object { Say "  $_" } }
if ($sync.Unknown) {
    Say ("Replaced, origin unknown ({0}; {1}): edited in game OR just an older repo version" -f $sync.Unknown.Count, $(if ($sync.FirstRun) { 'first run of this script, nothing to compare against' } else { 'not tracked at the last sync' }))
    $sync.Unknown | ForEach-Object { Say "  $_" }
}
if ($sync.Moved) { Say 'Moved out of the instance because the repo dropped them:'; $sync.Moved | ForEach-Object { Say "  $_" } }
Say ("Backup folder: {0}" -f $(if ($DryRun) { "(dry run, would be $backup)" } else { $backup }))
if ($DryRun) {
    # a dry run's sync only touched the scratch copy
    Remove-Item $scratch -Recurse -Force -ErrorAction SilentlyContinue
} else {
    New-Item -ItemType Directory -Force $backup | Out-Null
    $report | Set-Content (Join-Path $backup 'REPORT.txt') -Encoding utf8
}
Say 'Minecraft was not launched.'

if (-not $KeepWorktree) {
    TryG $Repo worktree remove --force $wt | Out-Null
    foreach ($p in $selected) { TryG $Repo update-ref -d "refs/af9-mas/pr$($p.number)" | Out-Null }
}
exit 0
