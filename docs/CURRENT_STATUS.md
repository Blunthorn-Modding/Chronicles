# Core 0.4.0 status

Core is the shared Fabric runtime for Chronicle campaigns. The current source baseline is on `main`; source changes go through pull requests. Core stays at 0.4.0 for this release. The matching Modrinth preparation uses Council 0.4.0, Quiet Below 0.2.0 and Journey 0.1.0, with exact Core 0.4.0 requirements on clients and servers.

## Implemented shared tools

- Sessions, pause/Building Mode, participant eligibility and permission checks.
- Public character cards, Player Roles, supplies, private role-issued books and spawn policy.
- Regions, Points, block sites, loot tables, books and discovery receipts.
- Events, flags, delays, sounds, encounter execution and saved Region-state changes.
- Scenario selection, portable reusable content/settings, and automatic quiet-period history archival.
- Optional Simple Voice Chat room integration and native HUD fallback.
- Companion-owned setup screens, Region subtype controls and revision-checked typed chest binding APIs.
- Optional public pronouns on a separate in-world nameplate line.

## Unreleased development

- [Death](DEATH_AND_RESPAWN.md) adds an ordered rule editor with dynamic damage causes, contextual conditions and run-owned death records. Core development version 0.4.1-dev.4 retains the ordinary respawn default.

- [Public countdown](PUBLIC_COUNTDOWN.md) adds shared game-master controls and a public boss bar driven by the active-play clock. Core development version 0.4.1-dev.2 exposes the API for companion screens.

- [Villager trades](VILLAGER_TRADES.md) provides profession and level trade pools, the shared item picker, explicit saved-offer rebuilds and scenario content export. The feature was reviewed in the 0.4.1-dev.1 test pack and is queued for a future Core release.

## Pronoun nameplates

Use the existing public character card to set up to 32 Unicode code points of plain-text pronouns. A blank field hides the extra line. `/chronicle players card set pronouns they/them` and `/chronicle players card clear pronouns` use the same validated profile field as the editor. Edits synchronize to connected clients even when the character name is unchanged; late joins and server restarts load saved values.

The extra line sits below the vanilla name/score label stack. Vanilla controls nameplate visibility, including team hiding, invisibility, HUD hiding, distance and sneaking. Core does not force hidden labels visible. Existing profile files and the existing display-name/card packet layouts remain unchanged; an additive optional server-to-client packet carries public pronouns only. Use this release's matching Core jar on clients and servers to see the new line.

## Remaining work and accepted limitation

Editable book and loot catalogs can retain entries when the same server configuration is reused across scenarios. Scenario-specific catalogs remain an optional, explicitly deferred enhancement. Separate server/configuration environments are the current supported authoring arrangement for independent custom profiles; this release does not redesign storage.

Core tools and companion compatibility have automated coverage. Final native UI, information-boundary, multiplayer/voice and production-map acceptance still belongs to each real campaign. Companion geography, narrative content and balance are not missing Core engines. Journey's implementation is owned by its separate repository; historical references calling it future work are superseded.

See [verification](VERIFICATION.md), the [backlog](BACKLOG.md), [release notes](releases/0.4.0/CHANGELOG.md) and [release upload guide](releases/0.4.0/PUBLISHING.md). Older milestone notes are retained as dated history; moved companion documents link to their owning repositories.
