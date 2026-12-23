<#
.SYNOPSIS  Moves the jars of mods that are part of AF9's own jars now out of an instance's mods folder, into the backup folder.

.DESCRIPTION
  A mod's jar is only moved when the installed AF9 jar really holds its replacement (the class named below is in that jar), so an
  instance with an older AF9 Core keeps the mod. Nothing is deleted. While an old jar is still there, AF9's own version stays off.
  Called by sync-instance.ps1 and, after it has installed the jars, by merge-and-sync.ps1. Close the game before running.

.PARAMETER Backup  Where the jars go (a folder "mods" inside it).
.PARAMETER Jars    Judge by these AF9 jars instead of the ones in the mods folder (merge-and-sync's dry run, which installs none).
.PARAMETER DryRun  Only say what would be moved.
#>
param(
    [Parameter(Mandatory)] [string] $Instance,
    [Parameter(Mandatory)] [string] $Backup,
    [string[]] $Jars,
    [switch] $DryRun
)
$ErrorActionPreference = 'Stop'
$mods = Join-Path $Instance 'mods'
if (-not (Test-Path -LiteralPath $mods)) { return }
Add-Type -AssemblyName System.IO.Compression.FileSystem

$merged = @(
    @{ Jar = 'AF9-Core-*.jar'; Class = 'com/af9/core/compat/MergedMods.class'
       Mods = 'blur-forge-*.jar', 'snowundertrees-*.jar', 'CraftingStationFix-*.jar', 'AI-Improvements-*.jar' }
    @{ Jar = 'Noviux-*.jar'; Class = 'me/cortex/voxy/forge/LeafCulling.class'
       Mods = , 'CullLessLeaves-*.jar' }
)

function Test-Entry([string] $jar, [string] $entry) {
    $zip = [IO.Compression.ZipFile]::OpenRead($jar)
    try { $null -ne $zip.GetEntry($entry) } finally { $zip.Dispose() }
}

if (-not $Jars) { $Jars = @(Get-ChildItem -LiteralPath $mods -Filter '*.jar' -File | ForEach-Object FullName) }
foreach ($rule in $merged) {
    $ours = @($Jars | Where-Object { (Split-Path $_ -Leaf) -like $rule.Jar })
    if (-not ($ours | Where-Object { Test-Entry $_ $rule.Class })) { continue }
    foreach ($pattern in $rule.Mods) {
        foreach ($old in Get-ChildItem -LiteralPath $mods -Filter $pattern -File) {
            $name = Split-Path $ours[0] -Leaf
            if ($DryRun) { "would move $($old.Name) out of the mods folder (part of $name now)"; continue }
            $target = Join-Path $Backup 'mods'
            New-Item -ItemType Directory -Force $target | Out-Null
            Move-Item -LiteralPath $old.FullName -Destination (Join-Path $target $old.Name) -Force
            "moved $($old.Name) out of the mods folder (part of $name now, backup: $target)"
        }
    }
}
