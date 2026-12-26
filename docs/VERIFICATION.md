# Verification

## 0.4.2 map setup release preparation - 26 December 2026

The matching set is Core/Council 0.4.2, Quiet Below 0.2.2 and Journey 0.1.2 with exact Core 0.4.2 pins. The gameplay candidate passed 2,453 Java tests across both targets (14 existing Windows symlink skips) and 72 native checks. These include the ordinary organizer setup/recovery/Heart/restart paths, inactive companion behavior, Council voting/lecterns, Journey template/Departure cancellation, and a combined mechanics profile. Final release build, class comparison, metadata and startup receipts are in `reports/map-setup-release-2026-12-26/` in the parent workspace. This record does not claim production-world or full multiplayer campaign acceptance. Publishing/deployment is separate from source merge.


## Historical 23 December multi-version verification

The multi-version build now checks both Fabric targets with one shared mod version. See [the layout and commands](MULTIVERSION.md). The 1.21.10 gameplay classes remain byte-identical to the 22 December release. The 1.21.1 port passed its ordinary Java suite, native synthetic character-card UI, all mixin-target class loads and combined online-mode server startup with each campaign selected. The optional FancyMenu/SpiffyHUD stack also initialized in the native client.

The 1.21.1 release record is `reports/mc-1.21.1-2026-12-23/REVIEW.md` in the parent workspace. This verification does not replace full multiplayer campaign, production-map, cross-world travel or live voice acceptance on 1.21.1. Existing detailed gameplay evidence below applies to its recorded Minecraft version.


## 0.4.1 release preparation — 22 December 2026

- Full Java 21 offline build passed with **643 tests passed and 6 existing skips**, no failures or errors. Production artifact metadata declares the final version and exact matching Core dependency where applicable.
- The final release JAR matches the gameplay-reviewed artifact byte for byte except for release metadata. The combined online-mode dedicated-server tests passed for all three selected scenarios and Core alone. Each scenario initialized its own registered death defaults.
- The previously reviewed villager trade editor and countdown are included, together with the new Death editor. Twelve native Core death checks and the companion review passed.
- Across the four mods, 1,213 Java tests passed with 7 existing skips. The companion death review passed 44 checks. Campaign-scale map, balance and group/voice acceptance remain pending.

Workspace evidence: `reports/modrinth-2026-12-22/`, `reports/death-rules-2026-12-22/`, and `reports/death-companion-review-2026-12-22/`. Use the matching version's Modrinth upload guide for the final release package.

## Granular death rules - 22 December 2026

- Core 0.4.1-dev.4 passed the full Java 21 offline build and Maven staging, with 643 passing tests and six existing skips. Council 0.4.1-dev.2, Quiet Below 0.2.1-dev.1 and Journey 0.1.1-dev.1 passed their exact-pin builds with 263, 241 and 66 passing tests respectively, and one existing Quiet Below skip.
- The final remapped Core jar passed nine native editor/runtime checks with two Minecraft clients. The checks cover an empty standalone policy, combined rules, multi-selection across searches, ordering, recent-attacker precedence, temporary spectator restoration, respawn exceptions and permanent exclusion.
- A separate two-client fixture passed three contextual rule checks: a nonmatching Region prevents an ALL rule, exact attacker/Region/dimension/biome/effect/role match together, and ANY matching works when one condition matches. The Java tests cover strict decoding, old policy migration, saved records, default seeding and replay archival.
- Dedicated online-mode startup checks used all three companion jars together and selected each packaged scenario in turn. Only its registered death policy was initialized. All three stopped cleanly without authentication errors. Full companion gameplay review, including the banquet poisoning sequence with adjusted outcomes, remains pending.
- See the shared workspace report at `reports/death-rules-2026-12-22/REVIEW.md` for native screenshots and individual results.

## Death & Respawn development - 21 December 2026

- Core 0.4.1-dev.3 passed the full offline build with 641 passing Java tests and six existing skips. The added tests cover defaults, overlapping rules, persisted settings/outcomes, invalid configuration and replay archival.
- A disposable server using the final remapped Core jar and two native development clients passed policy editing, ordinary respawn, sculk and ground-facing vein deaths, temporary spectator restoration, player-kill permanent death, refused self-enrollment and restart enforcement. A simulated interruption between the durable death outcome and membership update recovered at startup.
- Both destination choices were saved through the native editor. Actual authored-destination respawns, vanilla hardcore-world play and companion group acceptance were outside this focused native run. See `reports/death-respawn-2026-12-21/REVIEW.md` in the shared workspace.

## Public countdown development - 21 December 2026

- Core 0.4.1-dev.2 passed the offline build and all 635 executable Java tests, with six existing skipped tests.
- A disposable server using the remapped Core jar and two native development clients passed the U hotkey, operator authority, forged guest request rejection, public boss bar, pause/resume, saved restart, replacement, expiry without ending play, and dismissal.
- The final matching Council development build passed its 263 tests and the native Chancellor/header/Election regression. See the shared workspace report at `reports/public-countdown-2026-12-21/REVIEW.md`.

## Unreleased villager trade editor - 21 December 2026

- The 0.4.1-dev.1 review build passed the full Java 21 offline build with 632 passing tests and six existing skips.
- The native client opened all 65 vanilla profession-level catalogs, added a custom trade using the shared catalog picker, edited a native price and removed a native offer. Newly generated offers reflected the saved pool.
- An existing villager retained its saved offers until an explicit rebuild. A real trade interaction applied the rebuild, preserved experience, and saved the resulting offers across a dedicated server restart. Reopening the editor from Game setup also passed.
- The operator reviewed the test pack and approved the feature for the next release. Scenario exports capture the trade policy without pending rebuild generations, covered by the policy round-trip test.

The review pack receipt and native test evidence are in `../reports/villager-trades-dev1/`. The feature is queued in source with the existing Core version.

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
