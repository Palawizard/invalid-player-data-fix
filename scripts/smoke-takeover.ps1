# Checks of an update from 0.1.0 in the production smoke test (SPEC.md scenarios S20 and S19),
# dot-sourced by prod-smoke.ps1. Before the first start, Copy-FormerFiles puts the config file and
# the world folder of a real 0.1.0 server (fixtures/0.1.0) where that version wrote them. The
# server then starts with the published 0.1.0 JAR next to the release JAR, and
# Invoke-BothVersionsCheck checks that 0.1.0 works as if it were alone. That JAR is removed, and
# at the next start Invoke-TakeoverCheck checks that the mod moved both to its new name without
# changing a file.
# Works on Windows PowerShell 5.1 and on PowerShell 7.
# Uses from prod-smoke.ps1: $band, $Loader, $serverDir, $cacheRoot, Get-File. From
# smoke-helpers.ps1: Get-FileSnapshot. From smoke-scenarios.ps1: Invoke-RconCommand,
# Invoke-FirstJoin, Set-PlayerModes, Start-JoinBot, Wait-JoinBot, Wait-ForLog, Get-LogSince,
# Get-LatestLogLength, Get-PlayerIncidents, Get-IncidentSnapshot, Get-OfflineUuid, Install-JoinBot.

$formerFixtures = Join-Path $PSScriptRoot 'fixtures/0.1.0'

# SHA-256 of the JARs of the v0.1.0 release on GitHub.
$formerJarHashes = @{
    '1.20.1-fabric' = '185d024ec72381685baab3a6edf7bba89394745f48b615491c32d013222d0d57'
    '1.20.1-forge' = '94d37392e0c720cfc88561b6facc9e5b86c067888e776582af37548156905f61'
    '1.21.1-fabric' = 'b931c7ca544a21bb6891adb14397a63abe95c32810704e2845ee83f42d09ba7e'
    '1.21.1-forge' = '7ba47d3ade34f0b81a355f1fcc65d32eca7d6ac6d738248cac94546fdd161161'
    '1.21.1-neoforge' = 'c2db4bbb78b7ad44cef35d95e9997d11df8447b3ca251e205649eb40fec42853'
    '26.3-fabric' = 'b2b13c03ab80fb2f9719d904207dfb0648766601ea8e4f08b3dc55252f63803f'
    '26.3-forge' = 'e0c3a3567c7e4011939ffa96218924ba63ffdd56e1e669a81a8c9b1bdf5d30f9'
    '26.3-neoforge' = '0a52f578e2a0a468c2bb110ab671559198004f52d70e42c276384747c1d44534'
}
$formerConfig = ''
$formerWorld = ''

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

function Get-FormerJarName { return "player-data-rescue-$($band.compileTarget)-$Loader-0.1.0.jar" }

function Install-FormerJar {
    # The published 0.1.0 JAR of this band, checked against the hash of the release.
    $formerJar = Get-FormerJarName
    $file = Join-Path $cacheRoot "_former/$formerJar"
    Get-File -Url "https://github.com/Palawizard/player-data-rescue/releases/download/v0.1.0/$formerJar" -Destination $file
    $hash = (Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash
    if ($hash -ne $formerJarHashes["$($band.compileTarget)-$Loader"]) { throw "$formerJar has the SHA-256 $hash, which is not the one of the 0.1.0 release." }
    Copy-Item -LiteralPath $file -Destination (Join-Path $serverDir 'mods')
}

function Uninstall-FormerJar {
    # The server has stopped: from here on, nothing but the mod may change the files of 0.1.0.
    Remove-Item -LiteralPath (Join-Path $serverDir "mods/$(Get-FormerJarName)") -Force
    $script:formerConfig = (Get-FileHash -LiteralPath (Join-Path $serverDir 'config/playerdatarescue.json') -Algorithm SHA256).Hash
    $script:formerWorld = Get-FileSnapshot -Root (Join-Path $serverDir 'smokeworld/playerdatarescue')
}

function Invoke-BothVersionsCheck {
    # SPEC.md scenario S20. The placement of S20Bot fails because of its data (T3), then its file
    # is unreadable (T2): 0.1.0 handles both on every loader.
    param([System.Diagnostics.Process]$ServerProcess, [datetime]$Deadline)
    $script:scenarioServer = $ServerProcess
    $script:scenarioDeadline = $Deadline
    Install-JoinBot
    $player = 'S20Bot'
    if ((Get-LogSince -Offset 0) -notmatch '\[invalidplayerdatafix\].* stays off until the old JAR') { throw 'S20: the mod does not log that it stays off.' }
    Set-PlayerModes -Player $player -Modes 'attach'
    Invoke-FirstJoin -Id 'S20' -Player $player
    if (-not (Wait-ForLog -Offset 0 -Pattern "$player left the game")) { throw "S20: $player never left." }
    if (-not (Wait-ForLog -Offset 0 -Pattern "saved attachment pdrtest:broken of $player as int")) { throw "S20: the attachment of $player was not saved." }
    $offset = Get-LatestLogLength
    Set-PlayerModes -Player $player -Modes 'attach,placement-rejects-attachment'
    $output = Wait-JoinBot -Bot (Start-JoinBot -Player $player -StaySeconds 4)
    $log = Get-LogSince -Offset $offset
    if ($log -notmatch "pdrtest: deliberate failure: placement of $player") { throw "S20: the join of $player did not hit the test mod failure." }
    if ($log -notmatch "\[playerdatarescue\] rescued $player") { throw "S20: 0.1.0 did not rescue $player." }
    if ($output -notmatch 'left after staying') { throw "S20: 0.1.0 rescued $player, who still could not play: $output" }
    $offset = Get-LatestLogLength
    Set-PlayerModes -Player $player -Modes 'truncate'
    Wait-JoinBot -Bot (Start-JoinBot -Player $player -StaySeconds 2) | Out-Null
    if (-not (Wait-ForLog -Offset $offset -Pattern "truncated .*\.dat of $player")) { throw "S20: the file of $player was not truncated." }
    Set-PlayerModes -Player $player -Modes ''
    $output = Wait-JoinBot -Bot (Start-JoinBot -Player $player -StaySeconds 4)
    if ((Get-LogSince -Offset $offset) -notmatch "\[playerdatarescue\] the player file of $player cannot be read") { throw "S20: 0.1.0 did not see the unreadable file of $player." }
    if ($output -notmatch 'left after staying') { throw "S20: $player could not play after an unreadable file: $output" }
    $logged = @((Get-LogSince -Offset 0) -split "`r?`n" | Where-Object { $_ -match '/(WARN|ERROR)\]' -and $_.Contains('invalidplayerdatafix') -and $_ -notmatch 'stays off until the old JAR' })
    if ($logged.Count -gt 0) { throw "S20: the mod is off and still logs: $($logged -join ' | ')" }
    foreach ($name in 'config/invalidplayerdatafix.json', 'smokeworld/invalidplayerdatafix') {
        if (Test-Path -LiteralPath (Join-Path $serverDir $name)) { throw "S20: $name exists although the mod is off." }
    }
    $configs = @($formerFixtures, $serverDir | ForEach-Object { (Get-FileHash -LiteralPath (Join-Path $_ 'config/playerdatarescue.json') -Algorithm SHA256).Hash })
    if ($configs[0] -ne $configs[1]) { throw 'S20: config/playerdatarescue.json changed.' }
    $before = Get-FileSnapshot -Root (Join-Path $formerFixtures 'world/playerdatarescue')
    $kept = @((Get-FileSnapshot -Root (Join-Path $serverDir 'smokeworld/playerdatarescue')) -split "`n")
    $changed = @($before -split "`n" | Where-Object { $kept -notcontains $_ })
    if ($changed.Count -gt 0) { throw "S20: files of an earlier rescue changed: $($changed -join ', ')" }
    $answer = Invoke-RconCommand -Command 'playerdatafix list'
    if ($answer -notmatch 'Unknown or incomplete command') { throw "S20: /playerdatafix answers although the mod is off: $answer" }
    Write-Host "  S20: next to 0.1.0 the mod stays off and has no command, 0.1.0 rescued $player, who joined, also with an unreadable file, and the files of 0.1.0 keep their name and content"
}

function Invoke-TakeoverCheck {
    # Runs before any join: the command is then the first use of the world folder.
    $listed = Invoke-RconCommand -Command 'playerdatafix list S2Bot'
    foreach ($name in 'config/playerdatarescue.json', 'smokeworld/playerdatarescue') {
        if (Test-Path -LiteralPath (Join-Path $serverDir $name)) { throw "S19: $name is still there." }
    }
    $config = Join-Path $serverDir 'config/invalidplayerdatafix.json'
    if (-not (Test-Path -LiteralPath $config)) { throw 'S19: config/invalidplayerdatafix.json does not exist.' }
    if ((Get-FileHash -LiteralPath $config -Algorithm SHA256).Hash -ne $formerConfig) { throw 'S19: the config file changed when it moved.' }
    $world = Get-IncidentSnapshot
    if (-not $world -or $world -ne $formerWorld) { throw 'S19: smokeworld/invalidplayerdatafix does not hold the same files as the folder of 0.1.0.' }
    $incidents = @(Get-PlayerIncidents -Player 'S2Bot')
    if ($incidents.Count -ne 1) { throw "S19: $($incidents.Count) incident(s) of S2Bot, expected the one of 0.1.0." }
    if (-not $listed.Contains($incidents[0].Name)) { throw "S19: /playerdatafix list does not show $($incidents[0].Name): $listed" }
    $shown = Invoke-RconCommand -Command "playerdatafix show S2Bot $($incidents[0].Name)"
    if ($shown -notmatch 'run /playerdatafix restore' -or $shown -match '/pdrescue') { throw "S19: /playerdatafix show does not name the new command: $shown" }
    # The scenarios count the incidents and the failures in a row of their players from zero.
    foreach ($player in 'S2Bot', 'S20Bot') {
        Remove-Item -LiteralPath (Join-Path $serverDir "smokeworld/invalidplayerdatafix/$(Get-OfflineUuid -Name $player)") -Recurse -Force
    }
    return "S19 S2Bot: config file and world folder of 0.1.0 moved to the new name with the same SHA-256, nothing left under the old one, incident $($incidents[0].Name) listed"
}
