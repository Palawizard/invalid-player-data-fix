# Takeover check of the production smoke test (SPEC.md scenario S19), dot-sourced by
# prod-smoke.ps1. Before the server starts, Copy-FormerFiles puts the config file and the world
# folder of a real 0.1.0 server (fixtures/0.1.0) where that version wrote them. Once it runs,
# Invoke-TakeoverCheck checks that the mod moved both to its new name without changing a file.
# Works on Windows PowerShell 5.1 and on PowerShell 7.
# Uses from prod-smoke.ps1: $serverDir. From smoke-scenarios.ps1: Invoke-RconCommand,
# Get-PlayerIncidents.

$formerFixtures = Join-Path $PSScriptRoot 'fixtures/0.1.0'

function Get-FileSnapshot {
    # Every file under a folder with its SHA-256, one per line.
    param([string]$Root)
    if (-not (Test-Path -LiteralPath $Root)) { return '' }
    $full = (Get-Item -LiteralPath $Root).FullName
    $lines = @(Get-ChildItem -LiteralPath $full -Recurse -File | Sort-Object FullName | ForEach-Object {
            "$($_.FullName.Substring($full.Length)) $((Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash)"
        })
    return ($lines -join "`n")
}

function Copy-FormerFiles {
    # The config folder outlives a run, so what an earlier run left under either name goes first.
    $config = Join-Path $serverDir 'config'
    New-Item -ItemType Directory -Path $config, (Join-Path $serverDir 'smokeworld') -Force | Out-Null
    foreach ($name in 'invalidplayerdatafix.json', 'playerdatarescue.json') {
        $path = Join-Path $config $name
        if (Test-Path -LiteralPath $path) { Remove-Item -LiteralPath $path -Force }
    }
    Copy-Item -LiteralPath (Join-Path $formerFixtures 'config/playerdatarescue.json') -Destination $config
    Copy-Item -LiteralPath (Join-Path $formerFixtures 'world/playerdatarescue') -Destination (Join-Path $serverDir 'smokeworld') -Recurse
}

function Invoke-TakeoverCheck {
    # Runs before any join: the command is then the first use of the world folder.
    $player = 'S2Bot'
    $listed = Invoke-RconCommand -Command "playerdatafix list $player"
    $moves = @(
        @{ Former = 'config/playerdatarescue.json'; Current = 'config/invalidplayerdatafix.json'; Fixture = 'config/playerdatarescue.json' }
        @{ Former = 'smokeworld/playerdatarescue'; Current = 'smokeworld/invalidplayerdatafix'; Fixture = 'world/playerdatarescue' }
    )
    foreach ($move in $moves) {
        if (Test-Path -LiteralPath (Join-Path $serverDir $move.Former)) { throw "S19: $($move.Former) is still there." }
        $current = Join-Path $serverDir $move.Current
        if (-not (Test-Path -LiteralPath $current)) { throw "S19: $($move.Current) does not exist." }
        $fixture = Join-Path $formerFixtures $move.Fixture
        if (Test-Path -LiteralPath $fixture -PathType Leaf) {
            $same = (Get-FileHash -LiteralPath $fixture).Hash -eq (Get-FileHash -LiteralPath $current).Hash
        } else {
            $same = (Get-FileSnapshot -Root $fixture) -eq (Get-FileSnapshot -Root $current)
        }
        if (-not $same) { throw "S19: $($move.Current) does not hold the same files as the $($move.Former) of 0.1.0." }
    }
    $incidents = @(Get-PlayerIncidents -Player $player)
    if ($incidents.Count -ne 1) { throw "S19: $($incidents.Count) incident(s) of $player, expected the one of 0.1.0." }
    if (-not $listed.Contains($incidents[0].Name)) { throw "S19: /playerdatafix list does not show $($incidents[0].Name): $listed" }
    # S2 and S13 count the incidents and the failures in a row of this player from zero.
    Remove-Item -LiteralPath $incidents[0].Parent.FullName -Recurse -Force
    return "S19 ${player}: config file and world folder of 0.1.0 moved to the new name with the same SHA-256, nothing left under the old one, incident $($incidents[0].Name) listed"
}
