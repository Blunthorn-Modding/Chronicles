# Core 0.4.3 status

For Minecraft 1.21.1 and 1.21.10, Core 0.4.3 combines responsive saved Region operations, character names in Tab, smaller pronoun labels and the Minecraft 1.21.1 Debug shovel fix. Release verification is recorded under `reports/full-release-2026-12-28/` in the parent workspace.

## Historical 0.4.2 baseline

Core 0.4.2 supplies shared setup checks, single-subtype Region commands, reviewed physical Block-site setup actions, indexing confirmation warnings and room for the shipped combined mechanics profile. Menu protocol v14 requires matching client/server Core builds. The release set is Core/Council 0.4.2, Quiet Below 0.2.2 and Journey 0.1.2 with exact Core 0.4.2 dependencies. Both targets use the same mod version and remain separate artifacts.

The gameplay candidate passed the both-target Java suites and 72 native checks, including Quiet Below map setup and companion compatibility. Final release verification is recorded under `reports/map-setup-release-2026-12-26/` in the parent workspace. No installed world or released artifact is upgraded by merging source. Existing historical verification remains in [VERIFICATION.md](VERIFICATION.md).

## Implemented shared tools

- Sessions, pause/Building Mode, participant eligibility and permission checks.
- Public character cards, Player Roles, supplies, private role-issued books and spawn policy.
- Regions, Points, block sites, loot tables, books and discovery receipts.
- Events, flags, delays, sounds, encounter execution and saved Region-state changes.
- Scenario selection, portable reusable content/settings, and automatic quiet-period history archival.
- Optional Simple Voice Chat room integration and native HUD fallback.
- Companion-owned setup screens, Region subtype controls and revision-checked typed chest binding APIs.
- Optional public pronouns on a separate in-world nameplate line.

## Changes in 0.4.2

- Opt-in companion checks in Game setup and `/chronicle setup check`.
- Region subtype commands and reviewed actions on physical Block sites.
- Campaign-owned confirmation warnings, with existing constructor/API shapes retained.
- A bounded 32-tool registry for all shipped mechanics together; menu pagination stays unchanged.

## Historical changes in 0.4.1

- [Death](DEATH_AND_RESPAWN.md) adds an ordered rule editor with dynamic damage causes, contextual conditions and run-owned death records. Core retains the ordinary respawn default.

- [Public countdown](PUBLIC_COUNTDOWN.md) adds shared game-master controls and a public boss bar driven by the active-play clock. The API is available to companion screens.

- [Villager trades](VILLAGER_TRADES.md) provides profession and level trade pools, the shared item picker, explicit saved-offer rebuilds and scenario content export. The feature passed the organizer review and is included in this release.

## Pronoun nameplates

Use the existing public character card to set up to 32 Unicode code points of plain-text pronouns. A blank field hides the extra line. `/chronicle players card set pronouns they/them` and `/chronicle players card clear pronouns` use the same validated profile field as the editor. Edits synchronize to connected clients even when the character name is unchanged; late joins and server restarts load saved values.

The extra line sits below the vanilla name/score label stack. Vanilla controls nameplate visibility, including team hiding, invisibility, HUD hiding, distance and sneaking. Core does not force hidden labels visible. Existing profile files and the existing display-name/card packet layouts remain unchanged; an additive optional server-to-client packet carries public pronouns only. Use this release's matching Core jar on clients and servers to see the new line.

## Remaining work and accepted limitation

Editable book and loot catalogs can retain entries when the same server configuration is reused across scenarios. Scenario-specific catalogs remain an optional, explicitly deferred enhancement. Separate server/configuration environments are the current supported authoring arrangement for independent custom profiles; this release does not redesign storage.

Core tools and companion compatibility have automated coverage. Final native UI, information-boundary, multiplayer/voice and production-map acceptance still belongs to each real campaign. Companion geography, narrative content and balance are not missing Core engines. Journey's implementation is owned by its separate repository; historical references calling it future work are superseded.

See [verification](VERIFICATION.md), the [backlog](BACKLOG.md), [release notes](releases/0.4.2/CHANGELOG.md) and [release upload guide](releases/0.4.2/PUBLISHING.md). Older milestone notes are retained as dated history; moved companion documents link to their owning repositories.
