# Chronicle Core

Chronicle Core is the shared Fabric runtime and authoring foundation for Chronicle companions.

- Minecraft 1.21.1 and 1.21.10, Fabric Loader 0.19.5, Java 21. Fabric API is pinned separately for each target.
- Version: `0.4.2`.
- Source: `src/main` (common/server), `src/client` (client-only), tests under `src/test`.
- Build: `./gradlew build` or Windows `./gradlew.bat build`.
- Optional helper: `.\dev.ps1 -Task build -Offline`.

Core is installed separately by companions. Stage it locally with `.\gradlew.bat publishMavenJavaPublicationToWorkspaceRepository`. The default repository is `../packages/maven` and can be overridden with `-Pchronicle_maven_url=file:///...`. The coordinates are `io.github.chronicle:chronicle_core-mc<minecraft>:0.4.2` (for example `chronicle_core-mc1.21.1`). Use the version declared by your companion when choosing which Core jar to install.

Operators and authorized scenario game masters can press **U** to set, replace or stop a [public countdown](docs/PUBLIC_COUNTDOWN.md) visible at the top of every player's screen. The key is rebindable.

Operators can configure [Death](docs/DEATH_AND_RESPAWN.md) in the main editor, including ordered conditional outcomes. Respawn destinations are set through Players and Player Roles.

Core includes the villager trade editor under Game setup → Villager trades. See [villager trades](docs/VILLAGER_TRADES.md) for authoring, saved villagers and scenario exports.

The public character name appears above the player and in the Tab list. Name edits update the list immediately, including for players outside render distance; vanilla team styling and spectator italics are retained. The public character card's optional pronouns appear as a smaller line below the player's nameplate, with a 70:30 main-name-to-pronoun text-size ratio. Edit them in the character card or with `/chronicle players card set pronouns they/them`; `/chronicle players card clear pronouns` removes the line. Nameplates retain vanilla visibility rules. See [current status](docs/CURRENT_STATUS.md), [verification](docs/VERIFICATION.md) and the [0.4.2 changelog](docs/releases/0.4.2/CHANGELOG.md).

Companion repositories: [The Last Council](https://github.com/Blunthorn-Modding/Chronicles-The-Last-Council), [The Quiet Below](https://github.com/Blunthorn-Modding/Chronicles-The-Quite-Below), and [Journey](https://github.com/Blunthorn-Modding/Chronicles-Journey). Historical design and migration notes are indexed in [`docs/README.md`](docs/README.md).

[Automated releases](docs/AUTOMATED_RELEASES.md): publish this mod independently for both Minecraft targets. [Release-note guidelines](docs/RELEASE_NOTES.md).

[Contribution workflow](CONTRIBUTING.md): use pull requests into `main` and delete merged branches.

## Multi-version development

Both Minecraft targets live in this repository. `src/` holds shared source and the 1.21.10 baseline. `versions/1.21.1/src/` overrides only files that require older Minecraft/Fabric APIs; `versions/<minecraft>/gradle.properties` pins target dependencies. `gradle/minecraft.gradle` configures both Loom subprojects. Mod versions are declared once in root `gradle.properties` and stay the same between Minecraft releases.

- `./gradlew build`: build and test both targets.
- `./gradlew :1.21.1:build`: build and test Minecraft 1.21.1.
- `./gradlew :1.21.10:build`: build and test Minecraft 1.21.10.
- `./gradlew buildAndCollect`: collect Minecraft-qualified release and source jars in `build/libs`.
- Core only: `./gradlew publishMavenJavaPublicationToWorkspaceRepository` stages both matching Maven artifacts; `:1.21.1:publishMavenJavaPublicationToWorkspaceRepository` stages one.

Companions resolve `io.github.chronicle:chronicle_core-mc<minecraft>:0.4.2` from the staged repository. Install matching Minecraft targets for Core and every companion. Existing 1.21.10 release jars and their staged artifact remain available.

Use a fresh 1.21.1 world or a verified 1.21.1 backup. Minecraft 1.21.10 worlds are not a supported downgrade path. See [multi-version architecture](docs/MULTIVERSION.md).

[Minecraft 1.21.1 release notes](docs/releases/0.4.2/mc-1.21.1/CHANGELOG.md) and [upload settings](docs/releases/0.4.2/mc-1.21.1/PUBLISHING.md).
