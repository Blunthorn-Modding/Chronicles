# Verification

## Current 0.4.0 release preparation - 19 December 2026

- Full Java 21 offline build passed: **630 tests passed, 6 existing skips**, no failures or errors. Common/client compilation and the remapped production jar passed. Companion builds use their checked-in exact Core 0.4.0 pins, without version overrides.
- The final Core/Council/Quiet Below/Journey jars started together on isolated online-mode dedicated servers with each of the three scenarios selected. Each saved and stopped cleanly, with the expected world identity and no unexpected errors or authentication-service failures.
- Source tracking, documentation-link and diff checks passed. Prepared release artifacts preserve license/notice files and have SHA-256/SHA-512 checksums. The Modrinth package is manual upload preparation, not a publication receipt.
- The real two-client pronoun rehearsal passed nine phases: initial public-card save, live edit with unchanged name, clear, restore, scoreboard coexistence, team-hidden names, visible restoration, hidden HUD and saved-profile restart/late join. Screenshots were inspected. The added payload/cache tests cover plain text/Unicode validation and clearing stale client values.
- Pronouns use the existing saved field and an additive optional S2C packet; old display-name/card packet layouts and profile files remain intact. Sneaking, distance, invisibility and other nameplate visibility decisions stay with vanilla. The fixture used deliberately offline test identities on a marked localhost-only server; production authentication was not changed.

The latest ordinary suites cover 1,200 passing tests with seven existing skips across all four mods. Earlier explicit ecology scale checks were not repeated for this UI/metadata release. Full native campaign gameplay, production-map balance and live group/voice acceptance remain outstanding. Back up saves/configuration before upgrades; Journey backups include all managed dimensions.

Reproduce the normal build with `powershell -NoProfile -ExecutionPolicy Bypass -File ./dev.ps1 -Task build -Offline` after staging Core. Core staging uses `./dev.ps1 -Task publish -Offline`. Workspace evidence is in `../reports/core-040-modrinth-2026-12-19/`: exact expanded Gradle commands and jar hashes in `builds.json`, final server commands/logs in `runtime.json`, native render evidence in `native-latest.json`, and documentation-link results in `links-after.json`. Historical checks below remain dated records rather than claims about this release.

## Historical repository split verification - 5 December 2026

This verifies the repository/build split, not a new gameplay release.

- Java tests: 627 passed, 6 existing skips, no failures or errors.
- Independent Git directory and expected GitHub origin verified.
- Required README, contributor instructions, license, ignore rules and checksum-pinned Gradle wrapper present.
- Staged diff whitespace checks passed. The wrapper has executable mode for Unix checkouts.
- All 639 original module source files preserved; only Fabric version/dependency/contact metadata was adapted.
- Production artifact SHA-256: `2823949082fc715e3af292c75c976e7fa01441397e1a367ec2a886e0110849c6`.
- `powershell -NoProfile -ExecutionPolicy Bypass -File ./dev.ps1 -Task publish -Offline` passed. The publish task depends on Core checks.
- Shared Maven artifact equals the final built production jar and includes SnakeYAML with its license.
- All three companions compiled and tested against this staged artifact.
- Each production companion started with this Core on a disposable dedicated server, saved and stopped cleanly.

No installed worlds, player data or released artifacts were upgraded. Server
startup/loader checks do not establish client rendering, audio or gameplay
acceptance. The historical native harnesses, full acoustic suite and explicit
large ecology benchmarks were not rerun. First-time dependency downloads on
a clean machine were not tested; the migration used the existing cache.

Workspace evidence is in `../reports/split-verification.json`,
`../reports/split-runtime.json` and the matching build/runtime logs. These are
local evidence, not required source dependencies. Original history is retained
in the verified archive bundle described in MIGRATION.md.
