# Repository split verification — 5 December 2026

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
