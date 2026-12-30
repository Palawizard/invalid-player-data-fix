# Changelog

All notable changes to Invalid Player Data Fix are listed here. The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and versions follow [Semantic Versioning](https://semver.org/).

## [Unreleased]

### Fixed

- A message that the game refuses to send no longer ends the join of a rescued player. The error goes to the log.
- A previous save (`.dat_old`) that the game cannot load was reported as loaded. The log and the report now say that the player starts from scratch.
- A disk error on the folder of one player was taken for a player without incidents: `/playerdatafix list` left them out, and a restore waiting for them could be forgotten until a restart. The error is now in the log and in the list, the other players are not held back by it, and the folder is read again at the next join. An incident that cannot be read no longer stops the commands on the other ones either.
- When another mod failed on a restored stack dropped at the feet of a player with a full inventory, every stack of that restore dropped again at each join. The failed one is now noted in `/playerdatafix show`, and none drops twice.
- An entry to restore whose incident folder could not be read was dropped from the queue. It now stays queued until the folder can be read, and the other entries are restored.
- An entry was marked as restored when the game could not load the player file it had been put into. It is now marked as failed and can be restored again.
- After a server stop in the middle of a restore, an incident folder that could not be read at the next join let its entry be restored twice.
- A player file that the game fails to load although its format is valid is now backed up and reported too. On 1.20.1 the player then gets their previous save, when it can be read, instead of starting from scratch.
- When the save right after a rescue from an unreadable file fails, the report is still written and the messages are still sent.
- In singleplayer, a join that no rescue could help turned the rescue of that player off in every world until the game was restarted. It is now off in that world only, until it is opened again.

## [0.2.0] - 2026-12-30

Same Minecraft versions and loaders as 0.1.0.

### Added

- What the game deletes without an error is now set aside too, with its own report: an item, an effect or a vehicle whose mod is gone, a container that lost an item of a removed mod, with all its content (1.21.1 and 26.3), data of a removed mod (Forge capabilities, Fabric API attachments and `mod:key` entries), and on NeoForge an attachment that fails to load. Once the mod is back, `/playerdatafix restore` returns them; vehicles still cannot be restored.
- A message of its own for a player who only lost their vehicle.

### Changed

- The mod is now called Invalid Player Data Fix. It was Player Data Rescue in 0.1.0. Remove the old JAR when you update: with both installed, the new version stays off.
- `/pdrescue` is now `/playerdatafix`.
- `config/playerdatarescue.json` and `<world>/playerdatarescue/` move to `config/invalidplayerdatafix.json` and `<world>/invalidplayerdatafix/`, with every rescue made by 0.1.0. When both names exist, the new one is used and the old one is left as it is.
- Restoring an item whose mod is still missing sets it aside again in a new incident instead of losing it.

### Fixed

- A restored stack that had to drop at the player's feet kept a wrong count when it was saved by an older Minecraft version. It now goes through the game's own data fixes.
- A restored stack that the game cannot read was marked as restored and lost. The restore now fails and can be tried again.
- After a disk error, the mod could forget a waiting restore until the server restarted.
- In singleplayer, restores waiting in a backup that replaced the world were ignored until the game was restarted.
- A config file that the disk could not read was replaced by the defaults. It is now left as it is, with a warning in the log.

### Known limitations

- A vehicle that was set aside cannot be restored yet; its data is kept in the rescue folder.
- An item that stays in its slot but loses something other than an item is not noticed, and the slots that other mods add are not checked.
- On Fabric 1.20.1 without Fabric API, an effect of a removed mod can turn into another effect, because that version saves effects by number. The mod does not notice it.
- No NeoForge build for 1.20.1.

## [0.1.0] - 2026-12-07

First release, for Minecraft 1.20.1 (Forge, Fabric), 1.21.1 and 26.3 (Forge, Fabric, NeoForge).

### Added

- Rescue of a player whose saved data fails to load or to place them in the world ("Invalid player data"): the original files are backed up, every section and slot that still loads is kept, the parts that fail are set aside, and the player joins.
- When placement still fails, a second try on the same connection with a minimal profile (position, health, food and game mode), with every other section set aside.
- Fallback to `<uuid>.dat_old` when the player file is truncated or corrupted (done by the game itself on 1.21.1 and 26.3), and a fresh player when both files are unreadable, with the originals kept.
- Singleplayer and LAN host support: the host's data in `level.dat` (1.20.1, 1.21.1) or in their own player file (26.3).
- `report.txt` and `report.json` for each rescue, with the parts set aside, the errors and the suspected mods, and a message to online operators.
- Diagnosis of failures that do not come from the saved data: the vanilla disconnect is kept and a report names the suspected mod.
- Recurring issues: a part set aside at every join becomes one record, operators are told once per server start, and the record closes by itself once the part loads again.
- `/pdrescue` commands to list, show, restore, dismiss and export rescues. A restore never gives an entry twice.
- `config/playerdatarescue.json`: a master switch, switches for the player and operator messages, the command permission level, incident retention, the `.dat_old` fallback (1.20.1 only; later versions read it themselves), rescue of placement failures, the recurring threshold and full stack traces in the log.

### Known limitations

- Entries the game drops without any error (an item or an effect whose mod is gone, a vehicle of an unknown entity type, a NeoForge attachment that fails to decode) are not caught yet: the player joins and the entry is lost at the next save.
- A vehicle that was set aside cannot be restored yet; its data is kept in the rescue folder for manual recovery.
- No NeoForge build for 1.20.1.

[Unreleased]: https://github.com/Palawizard/invalid-player-data-fix/compare/v0.2.0...HEAD
[0.2.0]: https://github.com/Palawizard/invalid-player-data-fix/compare/v0.1.0...v0.2.0
[0.1.0]: https://github.com/Palawizard/invalid-player-data-fix/releases/tag/v0.1.0
