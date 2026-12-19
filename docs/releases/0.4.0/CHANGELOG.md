# Chronicle Core 0.4.0

For Minecraft Java 1.21.10 and Fabric. This is a beta release.

## Changes since public 0.3.3

- Show a character's optional public pronouns on their own line below the player nameplate. Edit the existing character card or use `/chronicle players card set pronouns they/them`; clearing the field removes the line.
- Synchronize pronoun changes, clears and saved values for connected players, late joins and server restarts. Vanilla nameplate visibility rules still apply. Existing character-card saves remain compatible.
- Support Journey's companion setup screens without losing the parent Core menu acknowledgement or returning to stale controls.
- Add companion-owned Region subtype setup controls and revision-checked typed chest binding helpers used by Journey's ship tools.
- Publish Core and companions from independent source repositories, with companions consuming a separately installed versioned Core artifact.
- Refresh current verification/status notes and repair links to historical documents now owned by companion repositories. Completed audio and history-archival work is no longer presented as missing Core functionality.

## Matching companion versions

Use this release's Core 0.4.0 on the server and every client. Matching companion releases are The Last Council 0.4.0, The Quiet Below 0.2.0 and Journey 0.1.0. Install only the companions you want; when several are installed, select the scenario before creating its world.

Requires Java 21+, Fabric Loader 0.19.5+ and Fabric API for Minecraft 1.21.10. The tested Fabric API is 0.138.4+1.21.10. Simple Voice Chat remains optional; the tested build is 1.21.10-2.6.22.

## Status

Automated checks and a native two-client pronoun render/synchronization rehearsal cover this update. Full campaign-group, production-map and live voice acceptance remain separate. Editable book/loot catalogs still require separate server configurations when authoring independent scenarios. Back up worlds and configuration before upgrading.
