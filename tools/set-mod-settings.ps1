<#
.SYNOPSIS  Sets the few settings of other mods that AF9's own world generation depends on, each only while it still has the mod's default (or a value this script set before).

.DESCRIPTION
  The settings files of these mods are written by the mods themselves on their first start and hold the player's own choices, so the repo does not carry
  copies of them. This changes single lines and nothing else: a line that somebody changed by hand is left alone and reported. The file is backed up first.
  Called by sync-instance.ps1; running it again does nothing.

.EXAMPLE   pwsh tools/set-mod-settings.ps1 -Instance "$env:USERPROFILE\curseforge\minecraft\Instances\Noviux LOD Test"
#>
param(
    [Parameter(Mandatory)] [string] $Instance,
    [string] $Backup = (Join-Path $Instance ("af9_sync_backup_" + (Get-Date -Format 'yyyyMMdd_HHmm')))
)
$ErrorActionPreference = 'Stop'
# see docs/streams-reflowing.md for why
# Old: values that earlier versions of this script set, they are ours to replace. Streams Reflowing 3 keeps the same keys in reflowing.properties.
$settings = foreach ($file in 'config/streamsreflowing.properties', 'config/reflowing.properties') {
    @{ File = $file; Key = 'underwaterFloraBiomeBlacklist'; Old = @(''); Value = '#minecraft:is_ocean' }
    @{ File = $file; Key = 'streamBiomeBlacklist'; Old = @('terrestria:caldera,terrestria:canyon', 'terrestria:caldera,terrestria:canyon,novigen:the_arctic')
       Value = 'terrestria:caldera,terrestria:canyon,novigen:the_arctic,novigen:hot_springs,novigen:acidic_plain' }
}
foreach ($group in $settings | Group-Object { $_.File }) {
    $path = Join-Path $Instance $group.Name
    if (-not (Test-Path -LiteralPath $path)) { continue } # the mod is not installed, or has not run yet: the next sync sets it
    $old = [IO.File]::ReadAllText($path)
    $text = $old
    foreach ($s in $group.Group) {
        $line = [regex]::Match($text, '(?m)^' + [regex]::Escape($s.Key) + '=([^\r\n]*)')
        if (-not $line.Success) { "setting not found, left alone: $($s.Key) in $($group.Name)"; continue }
        $now = $line.Groups[1].Value.Trim()
        if ($now -eq $s.Value) { continue }
        if ($now -notin $s.Old) { "changed by hand, left alone: $($s.Key)=$now in $($group.Name) (AF9 wants $($s.Value))"; continue }
        $text = $text.Remove($line.Index, $line.Length).Insert($line.Index, "$($s.Key)=$($s.Value)")
        "set $($s.Key)=$($s.Value) in $($group.Name)"
    }
    if ($text -cne $old) {
        $copy = Join-Path $Backup $group.Name
        New-Item -ItemType Directory -Force (Split-Path $copy) | Out-Null
        if (-not (Test-Path -LiteralPath $copy)) { Copy-Item -LiteralPath $path $copy }
        [IO.File]::WriteAllText($path, $text, [Text.UTF8Encoding]::new($false))
    }
}
