# Script test fixtures

## Boot logs

Server logs of real smoke runs (`scripts/prod-smoke.ps1`, 2026-11-24), cut down for `scripts/test-script-helpers.ps1`. Each file keeps the boot up to the "Done" line, a few lines around the mod's first scenario warning and the shutdown. Lines holding a local path or describing the machine (JVM, operating system) were removed.

| File | Run |
|---|---|
| `neoforge-1.21.1-boot.log` | NeoForge 21.1.266 on Minecraft 1.21.1, band `1.21-1.21.4`, `logs/with-mod.log` |
| `fabric-26.3-boot.log` | Fabric Loader 0.20.1 on Minecraft 26.3, band `26.3`, `logs/with-mod.log` |

## `0.1.0`

What the 0.1.0 release wrote on a real Fabric 26.3 server on 2026-12-27, copied as it was: its config file, and its world folder after scenario S2 (one incident of `S2Bot`, one part set aside). `scripts/smoke-takeover.ps1` puts it in place to check that a later version leaves it alone next to the 0.1.0 JAR (S20), then takes it over (S19), and `FormerIncidentTest` in `core` restores its incident. Do not edit these files.
