# Core 0.4.1 status

## Minecraft 1.21.1 and 1.21.10 targets

The multi-version build now checks both Fabric targets with one shared mod version. See [the layout and commands](MULTIVERSION.md). The 1.21.10 gameplay classes remain byte-identical to the 22 December release. The 1.21.1 port passed its ordinary Java suite, native synthetic character-card UI, all mixin-target class loads and combined online-mode server startup with each campaign selected. The optional FancyMenu/SpiffyHUD stack also initialized in the native client.

The 1.21.1 release record is `reports/mc-1.21.1-2026-12-23/REVIEW.md` in the parent workspace. This verification does not replace full multiplayer campaign, production-map, cross-world travel or live voice acceptance on 1.21.1. Existing detailed gameplay evidence below applies to its recorded Minecraft version.


Core is the shared Fabric runtime for Chronicle campaigns. The current source baseline is on `main`; source changes go through pull requests. The matching Modrinth preparation uses Core 0.4.1, Council 0.4.1, Quiet Below 0.2.1 and Journey 0.1.1, with exact Core 0.4.1 requirements on clients and servers.

## Implemented shared tools

- Sessions, pause/Building Mode, participant eligibility and permission checks.
- Public character cards, Player Roles, supplies, private role-issued books and spawn policy.
- Regions, Points, block sites, loot tables, books and discovery receipts.
- Events, flags, delays, sounds, encounter execution and saved Region-state changes.
- Scenario selection, portable reusable content/settings, and automatic quiet-period history archival.
- Optional Simple Voice Chat room integration and native HUD fallback.
- Companion-owned setup screens, Region subtype controls and revision-checked typed chest binding APIs.
- Optional public pronouns on a separate in-world nameplate line.

## Changes in 0.4.1

- [Death](DEATH_AND_RESPAWN.md) adds an ordered rule editor with dynamic damage causes, contextual conditions and run-owned death records. Core retains the ordinary respawn default.

- [Public countdown](PUBLIC_COUNTDOWN.md) adds shared game-master controls and a public boss bar driven by the active-play clock. The API is available to companion screens.

- [Villager trades](VILLAGER_TRADES.md) provides profession and level trade pools, the shared item picker, explicit saved-offer rebuilds and scenario content export. The feature passed the organizer review and is included in this release.

## Pronoun nameplates

Use the existing public character card to set up to 32 Unicode code points of plain-text pronouns. A blank field hides the extra line. `/chronicle players card set pronouns they/them` and `/chronicle players card clear pronouns` use the same validated profile field as the editor. Edits synchronize to connected clients even when the character name is unchanged; late joins and server restarts load saved values.

The extra line sits below the vanilla name/score label stack. Vanilla controls nameplate visibility, including team hiding, invisibility, HUD hiding, distance and sneaking. Core does not force hidden labels visible. Existing profile files and the existing display-name/card packet layouts remain unchanged; an additive optional server-to-client packet carries public pronouns only. Use this release's matching Core jar on clients and servers to see the new line.

## Remaining work and accepted limitation

Editable book and loot catalogs can retain entries when the same server configuration is reused across scenarios. Scenario-specific catalogs remain an optional, explicitly deferred enhancement. Separate server/configuration environments are the current supported authoring arrangement for independent custom profiles; this release does not redesign storage.

Core tools and companion compatibility have automated coverage. Final native UI, information-boundary, multiplayer/voice and production-map acceptance still belongs to each real campaign. Companion geography, narrative content and balance are not missing Core engines. Journey's implementation is owned by its separate repository; historical references calling it future work are superseded.

See [verification](VERIFICATION.md), the [backlog](BACKLOG.md), [release notes](releases/0.4.1/CHANGELOG.md) and [release upload guide](releases/0.4.1/PUBLISHING.md). Older milestone notes are retained as dated history; moved companion documents link to their owning repositories.
