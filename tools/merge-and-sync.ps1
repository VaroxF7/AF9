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
    4. Builds the result: compile + jar only (`gradlew assemble`; the PRs' own threads ran the tests), in one persistent worktree
       (<WorkRoot>\wt, warm incremental builds, Gradle daemon), novigen/af9-core in parallel and noviux after novigen. A module is skipped
       when its content (git tree hash) was already built green (<WorkRoot>\stamps.json, jars kept in <WorkRoot>\artifacts).
       -Verify runs the full `gradlew build` with the tests instead. A compile error or a red test: STOP, nothing is merged or synced.
    5. Squash-merges the PRs on GitHub in number order, each pinned to the tested head SHA (a PR that moved since the test is refused by GitHub).
       If main then differs from the tested tree (somebody else pushed), main is built and tested again first.
    6. Runs tools/sync-instance.ps1 (kubejs + config; your FTB quest edits are kept, see that script), then installs the jars
       (Novigen, Noviux, AF9-Core, AF9-Flavoured-Gtceu) into <instance>\mods. Replaced jars and files are moved/copied into the backup folder
       <instance>\af9_sync_backup_<tag>. Jar versions are checked (no "local" versions; af9-core and the fork match main).
       Mods that became part of AF9's own jars leave the mods folder the same way (move-merged-mods.ps1 holds the list).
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
.PARAMETER Verify          Full `gradlew build` with all tests of the changed modules (slow). Without it: compile + jar only.
.PARAMETER Fresh           Ignore the build stamps and run `clean` first (full rebuild of everything).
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
    [switch] $Verify,
    [switch] $Fresh
)
$ErrorActionPreference = 'Stop'
if ($SkipBuild -and -not $DryRun) { throw '-SkipBuild is only allowed with -DryRun (nothing may be merged or synced untested).' }
if (-not $Repo) { $Repo = Split-Path (Split-Path $MyInvocation.MyCommand.Path -Parent) -Parent }
$Repo = (Resolve-Path $Repo).Path
$runStart = Get-Date
$stamp = Get-Date -Format 'yyyyMMdd_HHmmss'
$report = New-Object System.Collections.Generic.List[string]
$mods = Join-Path $Instance 'mods'

function Say([string] $text = '') { Write-Host $text; $report.Add($text) }
function Step([string] $text) { Say ''; Say ("[{0:HH:mm:ss}] {1}" -f (Get-Date), $text) }
function Fail([string] $text, [int] $code = 1) {
    Say ''; Say "STOPPED: $text"
    Say 'Nothing further was done.'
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
# one persistent worktree: its build folders stay warm between runs (incremental compiles), it is reset to origin/main each time
$script:wt = $wt = Join-Path $WorkRoot 'wt'
New-Item -ItemType Directory -Force $WorkRoot | Out-Null
TryG $Repo worktree prune | Out-Null
if (Test-Path (Join-Path $wt '.git')) {
    RunG $wt checkout --quiet --force --detach $baseSha | Out-Null
    RunG $wt reset --quiet --hard $baseSha | Out-Null
    RunG $wt clean -fdq -e build -e .build -e dist | Out-Null
} else {
    if (Test-Path $wt) { Fail "$wt exists but is not a git worktree. Delete that folder and run again." 2 }
    RunG $Repo worktree add --quiet --detach $wt $baseSha | Out-Null
}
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

# ---------- build (incremental, in parallel, with stamps) ----------
# Normal run: compile + jar only (`assemble`) of the modules whose content changed; the PRs' own threads ran the tests. -Verify: full `build` with the tests.
# A module is rebuilt only when its content (git tree hash of its folder and of what it depends on) has no stamp from an earlier green build in
# <WorkRoot>\stamps.json; the jars of a stamped build are kept in <WorkRoot>\artifacts. -Fresh ignores the stamps and cleans.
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
$stampFile = Join-Path $WorkRoot 'stamps.json'
$timeFile = Join-Path $WorkRoot 'timings.json'
$artifactRoot = Join-Path $WorkRoot 'artifacts'
function Read-Json([string] $path) { $h = @{}; if (Test-Path $path) { try { (Get-Content $path -Raw | ConvertFrom-Json -AsHashtable).GetEnumerator() | ForEach-Object { $h[$_.Key] = $_.Value } } catch { } }; $h }
$stamps = Read-Json $stampFile
$timings = Read-Json $timeFile
$defaultSeconds = @{ 'novigen|assemble' = 60; 'noviux|assemble' = 90; 'af9-core|assemble' = 90; 'novigen|build' = 270; 'noviux|build' = 360; 'af9-core|build' = 150 }
function Format-Est([string] $project, [string] $task) {
    $k = "$project|$task"; $sec = if ($timings.ContainsKey($k)) { [int]$timings[$k] } else { $defaultSeconds[$k] }
    $how = if ($timings.ContainsKey($k)) { 'last time' } else { 'first-run guess, can be several times more' }
    "~{0}s ({1})" -f $sec, $how
}
function Q([string] $a) { if ($a -match '\s') { '"' + $a + '"' } else { $a } }
function Get-Tree([string] $tree, [string] $path) { $r = TryG $tree rev-parse "HEAD:$path"; if ($r.Code -eq 0) { ([string]($r.Out | Select-Object -First 1)).Trim() } else { 'none' } }

function Start-Gradle([string] $project, [string] $task, [string[]] $extra) {
    $dir = Join-Path $script:buildTree $project
    $wrapper = Join-Path $dir $gradlewName   # by full path: PowerShell does not run a program from the current folder by its bare name
    if (-not (Test-Path $wrapper)) { Fail "$wrapper does not exist (is $project part of this checkout?)." }
    Remove-Item (Join-Path $dir 'build\test-results') -Recurse -Force -ErrorAction SilentlyContinue
    $a = @(); if ($Fresh) { $a += 'clean' }
    $a += @($task, '--daemon', '--console=plain') + $extra
    if ($JavaInstallations) { $a += "-Porg.gradle.java.installations.paths=$($JavaInstallations -join ',')" }
    $log = Join-Path $logDir "$project.log"
    $p = Start-Process -FilePath $wrapper -ArgumentList (($a | ForEach-Object { Q $_ }) -join ' ') -WorkingDirectory $dir -RedirectStandardOutput $log -RedirectStandardError "$log.err" -NoNewWindow -PassThru
    $null = $p.Handle
    [pscustomobject]@{ Project = $project; Task = $task; Proc = $p; Log = $log; Started = Get-Date; Dir = $dir }
}
function Complete-Gradle($run, [string] $key, [string] $jarPattern, [hashtable] $extraJars) {
    $run.Proc.WaitForExit()
    $code = $run.Proc.ExitCode
    $secs = [int]((Get-Date) - $run.Started).TotalSeconds
    $counts = Get-TestCounts $run.Dir
    $res = [pscustomobject]@{ Project = $run.Project; Code = $code; Counts = $counts; Seconds = $secs; Log = $run.Log; Cached = $false; Verified = ($run.Task -eq 'build'); Jar = $null; Stamped = $null }
    Say ("  {0}: {1} in {2}s{3}" -f $run.Project, $(if ($code -eq 0) { 'OK' } else { 'FAILED' }), $secs, $(if ($res.Verified) { ", tests $($counts.Tests), failures $($counts.Failures), errors $($counts.Errors), skipped $($counts.Skipped)" } else { ', compiled + jarred, tests not run' }))
    if ($code -ne 0 -or $counts.Failures -gt 0 -or $counts.Errors -gt 0) { return $res }
    # no "newer than the start" test: Gradle leaves an up-to-date jar untouched, and it is then still the right one for these inputs
    $jar = Get-JarIn (Join-Path $run.Dir 'build\libs') $jarPattern ([datetime]::MinValue)
    if (-not $jar) { Fail "$($run.Project) built but no $jarPattern was produced (log: $($run.Log))." }
    $dest = Join-Path $artifactRoot ("{0}-{1}" -f $run.Project, $key.Substring(0, [Math]::Min(12, $key.Length)))
    New-Item -ItemType Directory -Force $dest | Out-Null
    Get-ChildItem $dest -File | Remove-Item -Force
    Copy-Item $jar.FullName $dest
    $entry = @{ jar = (Join-Path $dest $jar.Name); verified = $res.Verified; tests = $counts.Tests; failures = $counts.Failures; skipped = $counts.Skipped; seconds = $secs; time = (Get-Date -Format o); extra = @{} }
    foreach ($e in $extraJars.GetEnumerator()) {
        $f = Get-JarIn (Join-Path $run.Dir $e.Value.Dir) $e.Value.Pattern ([datetime]::MinValue)
        if ($e.Value.Required -and -not $f) { Fail "$($run.Project): $($e.Value.Pattern) missing after the build." }
        if ($f) { Copy-Item $f.FullName $dest; $entry.extra[$e.Key] = (Join-Path $dest $f.Name) }
    }
    $stamps["$($run.Project)|$key"] = $entry
    $timings["$($run.Project)|$($run.Task)"] = $secs
    $res.Stamped = $entry; $res.Jar = $entry.jar
    $res
}
function Use-Stamp([string] $project, [string] $key) {
    $e = $stamps["$project|$key"]
    if (-not $e) { return $null }
    if ($Fresh) { return $null }
    if ($Verify -and -not $e.verified) { return $null }
    if (-not (Test-Path $e.jar)) { return $null }
    foreach ($x in $e.extra.Values) { if (-not (Test-Path $x)) { return $null } }
    $e
}

$builds = @()
$jars = @{}
function Build-All([string] $tree, [string] $name) {
    $script:buildTree = $tree; $script:builds = @(); $script:jars = @{}
    if ($SkipBuild) { Say '  -SkipBuild: nothing is built (script test only).'; return $true }
    $task = if ($Verify) { 'build' } else { 'assemble' }
    $emb = Get-ChildItem $mods -Filter 'embeddium-*.jar' -ErrorAction SilentlyContinue | Sort-Object LastWriteTime -Descending | Select-Object -First 1
    $neo = Get-ChildItem $mods -Filter 'neovis-*.jar' -ErrorAction SilentlyContinue | Sort-Object LastWriteTime -Descending | Select-Object -First 1
    if (-not $emb -or -not $neo) { Fail "noviux needs embeddium-*.jar and neovis-*.jar in $mods (compileOnly) and did not find both." 2 }
    $tNov = Get-Tree $tree 'novigen'; $tFork = Get-Tree $tree 'gtceu-fork'; $tCore = Get-Tree $tree 'af9-core'; $tNvx = Get-Tree $tree 'noviux'
    $keyNov = $tNov
    $keyCore = "$tCore-$tFork"
    $keyNvx = "$tNvx-$tNov-$($emb.Name)-$($emb.Length)-$($neo.Name)-$($neo.Length)"
    $keyNvx = [BitConverter]::ToString([Security.Cryptography.SHA256]::Create().ComputeHash([Text.Encoding]::UTF8.GetBytes($keyNvx))).Replace('-', '').Substring(0, 40)
    $keyCore = [BitConverter]::ToString([Security.Cryptography.SHA256]::Create().ComputeHash([Text.Encoding]::UTF8.GetBytes($keyCore))).Replace('-', '').Substring(0, 40)
    $forkVer = ((Get-Content (Join-Path $tree 'af9-core\gradle.properties')) -match '^gtceu_fork_version=').Split('=')[1].Trim()
    $results = @{}
    $eNov = Use-Stamp 'novigen' $keyNov; $eCore = Use-Stamp 'af9-core' $keyCore; $eNvx = Use-Stamp 'noviux' $keyNvx
    foreach ($x in @(@('novigen', $eNov), @('noviux', $eNvx), @('af9-core', $eCore))) {
        if ($x[1]) { Say ("  {0}: unchanged since a green build ({1}), skipped" -f $x[0], $x[1].time.ToString().Substring(0, 10)) }
        else { Say ("  {0}: needs {1}, estimate {2}" -f $x[0], $task, (Format-Est $x[0] $task)) }
    }
    $running = @{}
    if (-not $eCore) { $running['af9-core'] = Start-Gradle 'af9-core' $task @() }
    if (-not $eNov) { $running['novigen'] = Start-Gradle 'novigen' $task @() }
    $ok = $true
    $novJar = if ($eNov) { $eNov.jar } else { $null }
    $novDev = if ($eNov) { $eNov.extra['dev'] } else { $null }
    if ($running['novigen']) {
        $dev = @{}; if ($Verify) { $dev['dev'] = @{ Dir = 'build\libs'; Pattern = 'Novigen-*-dev.jar'; Required = $true } }
        $r = Complete-Gradle $running['novigen'] $keyNov 'Novigen-*.jar' $dev; $results['novigen'] = $r
        if ($r.Jar) { $novJar = $r.Jar; $novDev = $r.Stamped.extra['dev'] } else { $ok = $false }
    }
    if ($ok -and -not $eNvx) {
        $x = @("-PembeddiumJar=$($emb.FullName)", "-PneovisJar=$($neo.FullName)", "-PnovigenJar=$novJar")
        if ($Verify -and $novDev) { $x += "-PnovigenDevJar=$novDev" }
        $running['noviux'] = Start-Gradle 'noviux' $task $x
        $r = Complete-Gradle $running['noviux'] $keyNvx 'Noviux-Beta-*.jar' @{}; $results['noviux'] = $r
        if (-not $r.Jar) { $ok = $false }
    }
    if ($running['af9-core']) {
        $r = Complete-Gradle $running['af9-core'] $keyCore 'AF9-Core-*.jar' @{}; $results['af9-core'] = $r
        if ($r.Jar) {
            $dist = Join-Path $tree "gtceu-fork\dist\AF9-Flavoured-Gtceu-$forkVer.jar"
            if (-not (Test-Path $dist)) {
                $m2 = Get-ChildItem (Join-Path $HOME '.m2\repository') -Recurse -Filter "gtceu-1.20.1-$forkVer.jar" -ErrorAction SilentlyContinue | Select-Object -First 1
                if (-not $m2) { Fail "GTCEu fork ${forkVer}: neither gtceu-fork\dist nor mavenLocal holds its jar." }
                New-Item -ItemType Directory -Force (Split-Path $dist) | Out-Null; Copy-Item $m2.FullName $dist
            }
            $destDir = Split-Path $r.Jar
            Copy-Item $dist $destDir -Force
            $r.Stamped.extra['fork'] = Join-Path $destDir (Split-Path $dist -Leaf)
        } else { $ok = $false }
    }
    if ($true) {
        # keep the newest 5 stamps per project, drop the older ones and their jars
        foreach ($proj in 'novigen', 'noviux', 'af9-core') {
            $mine = @($stamps.Keys | Where-Object { $_ -like "$proj|*" } | Sort-Object { $stamps[$_].time } -Descending)
            foreach ($k in ($mine | Select-Object -Skip 5)) { Remove-Item (Split-Path $stamps[$k].jar) -Recurse -Force -ErrorAction SilentlyContinue; $stamps.Remove($k) }
        }
        # a stamp only ever says "this exact content built green", so the green modules are stamped even when another one failed
        $stamps | ConvertTo-Json -Depth 6 | Set-Content $stampFile -Encoding utf8
        $timings | ConvertTo-Json | Set-Content $timeFile -Encoding utf8
    }
    foreach ($proj in 'novigen', 'noviux', 'af9-core') {
        $r = $results[$proj]
        $e = if ($r) { $r.Stamped } else { switch ($proj) { 'novigen' { $eNov } 'noviux' { $eNvx } 'af9-core' { $eCore } } }
        if ($r) { $r.Cached = $false; $script:builds += $r }
        elseif ($e) { $script:builds += [pscustomobject]@{ Project = $proj; Code = 0; Counts = [pscustomobject]@{ Tests = $e.tests; Failures = $e.failures; Errors = 0; Skipped = $e.skipped; Failed = @() }; Seconds = 0; Log = $null; Cached = $true; Verified = [bool]$e.verified; Jar = $e.jar; Stamped = $e } }
    }
    if (-not $ok) {
        $bad = $script:builds | Where-Object { $_.Code -ne 0 -or $_.Counts.Failures -gt 0 -or $_.Counts.Errors -gt 0 } | Select-Object -First 1
        Say ''; Say "RED: $($bad.Project) failed. Log: $($bad.Log)"
        if ($bad.Counts.Failed.Count) { Say 'Failing tests:'; $bad.Counts.Failed | Select-Object -First 30 | ForEach-Object { Say "  $_" } }
        else {
            Say 'Build errors (from the log):'
            Get-Content $bad.Log, "$($bad.Log).err" -ErrorAction SilentlyContinue | Where-Object { $_ -match 'error:|What went wrong|FAILED|Execution failed' } | Select-Object -First 25 | ForEach-Object { Say "  $_" }
        }
        return $false
    }
    foreach ($b in $script:builds) { $script:jars[$b.Project] = Get-Item $b.Jar }
    $script:jars['fork'] = Get-Item (($script:builds | Where-Object Project -eq 'af9-core').Stamped.extra['fork'])
    return $true
}

Step ("Build ({0}) of the merged tree" -f $(if ($Verify) { 'full build WITH tests (-Verify)' } else { 'compile + jar only; tests are skipped, use -Verify for them' }))
$script:buildTree = $wt
$ok = Build-All $wt 'candidate'
if (-not $ok) { Fail 'the build failed, so nothing was merged and nothing was synced.' }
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
        if (-not $ok) { Fail "main $($finalSha.Substring(0,8)) is RED after the merge. Merged PRs stay merged; nothing was synced." }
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
            if ($rel -like 'mods[\\/]*') { continue }   # reported on its own, see move-merged-mods.ps1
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
    $mergedMods = @()
    if ($jarPlan) { $mergedMods = @(& (Join-Path $wt 'tools\move-merged-mods.ps1') -Instance $Instance -Backup $backup -Jars @($jarPlan | ForEach-Object { $_.New.FullName }) -DryRun) }
    $mergedMods | ForEach-Object { Say "  $_" }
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
    $mergedMods = @(& (Join-Path $wt 'tools\move-merged-mods.ps1') -Instance $Instance -Backup $backup)
    $mergedMods | ForEach-Object { Say "  $_" }
    # third-party mods the repo's assets need (Novileaves' snowy leaves use Fusion's composite models): install when missing
    $needed = @(@{ Name = 'Fusion'; Pattern = 'fusion-*-forge-mc1.20.1.jar'; Project = 'p19vrgc2'; Version = '1.3.18.1-forge-mc1.20.1' })
    foreach ($n in $needed) {
        if (Get-ChildItem $mods -Filter $n.Pattern -ErrorAction SilentlyContinue) { continue }
        try {
            $ver = Invoke-RestMethod "https://api.modrinth.com/v2/project/$($n.Project)/version?game_versions=%5B%221.20.1%22%5D&loaders=%5B%22forge%22%5D" |
                Where-Object { $_.version_number -eq $n.Version } | Select-Object -First 1
            $f = $ver.files | Where-Object { $_.primary } | Select-Object -First 1
            $dst = Join-Path $mods $f.filename
            Invoke-WebRequest $f.url -OutFile $dst
            if ((Get-FileHash $dst -Algorithm SHA512).Hash -ne $f.hashes.sha512.ToUpper()) { Remove-Item $dst -Force; throw 'hash mismatch' }
            Say "  installed $($n.Name): $($f.filename)"
        } catch { Say "  WARNING: could not install $($n.Name) ($($_.Exception.Message)); snowy leaves need it, add it by hand." }
    }
}

# ---------- report ----------
Step 'REPORT'
Say ("Mode: {0}   commit: {1}" -f $(if ($DryRun) { 'DRY RUN (nothing merged, instance untouched)' } else { 'real' }), $shortSha)
Say ("PRs {0}: {1}" -f $(if ($DryRun) { 'that would be merged' } else { 'merged' }), $(if ($merged) { ($merged | ForEach-Object { "#$($_.number)" }) -join ', ' } else { 'none' }))
if ($conflicted) { Say ("PRs left out because of conflicts: " + (($conflicted | ForEach-Object { "#$($_.number)" }) -join ', ')) }
foreach ($s in $skipped) { Say ("PR #{0} not merged: {1}" -f $s.Number, $s.Why) }
if ($SkipBuild) { Say 'Tests: NOT RUN (-SkipBuild).' }
foreach ($b in $testSummary) {
    if ($b.Cached -and $b.Verified) { Say ("Tests {0}: {1} run, {2} failed (green stamp of an earlier identical build)" -f $b.Project, $b.Counts.Tests, $b.Counts.Failures) }
    elseif ($b.Verified) { Say ("Tests {0}: {1} run, {2} failed, {3} errors, {4} skipped ({5}s)" -f $b.Project, $b.Counts.Tests, $b.Counts.Failures, $b.Counts.Errors, $b.Counts.Skipped, $b.Seconds) }
    else { Say ("Tests {0}: NOT RUN, compiled and jarred only{1}; run with -Verify for the tests" -f $b.Project, $(if ($b.Cached) { ' (identical earlier build reused)' } else { " ($($b.Seconds)s)" })) }
}
Say ("Total time: {0:N0}s" -f ((Get-Date) - $runStart).TotalSeconds)
foreach ($p in $jarPlan) { Say ("Jar {0}: {1} (version {2}){3}" -f $p.Key, $p.New.Name, $p.Version, $(if ($p.Same) { ', identical to the installed one' } else { '' })) }
foreach ($m in $mergedMods) { Say "Mod now part of AF9: $m" }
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

foreach ($p in $selected) { TryG $Repo update-ref -d "refs/af9-mas/pr$($p.number)" | Out-Null }
# old per-run logs and unreferenced artifacts
Get-ChildItem $WorkRoot -Directory -Filter 'logs-*' | Sort-Object Name -Descending | Select-Object -Skip 8 | Remove-Item -Recurse -Force -ErrorAction SilentlyContinue
exit 0
