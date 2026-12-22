# Chronicle Core

Chronicle Core is the shared Fabric runtime and authoring foundation for Chronicle companions.

- Minecraft 1.21.10, Fabric Loader 0.19.5, Fabric API 0.138.4+1.21.10, Java 21.
- Development version: `0.4.1-dev.4`. Previous shared release baseline: `0.4.0`.
- Source: `src/main` (common/server), `src/client` (client-only), tests under `src/test`.
- Build: `./gradlew build` or Windows `./gradlew.bat build`.
- Optional helper: `.\dev.ps1 -Task build -Offline`.

Core is installed separately by companions. Stage it locally with `.\gradlew.bat publishMavenJavaPublicationToWorkspaceRepository`. The default repository is `../packages/maven` and can be overridden with `-Pchronicle_maven_url=file:///...`. The coordinates for this branch are `io.github.chronicle:chronicle_core:0.4.1-dev.4`. Use the version declared by your companion when choosing which Core jar to install.

Operators and authorized scenario game masters can press **U** to set, replace or stop a [public countdown](docs/PUBLIC_COUNTDOWN.md) visible at the top of every player's screen. The key is rebindable.

Operators can configure [Death](docs/DEATH_AND_RESPAWN.md) in the main editor, including ordered conditional outcomes. Respawn destinations are set through Players and Player Roles.

The development source includes the unreleased villager trade editor under Game setup → Villager trades. See [villager trades](docs/VILLAGER_TRADES.md) for authoring, saved villagers and scenario exports.

The public character card's optional pronouns appear below the player's nameplate. Edit them in the character card or with `/chronicle players card set pronouns they/them`; `/chronicle players card clear pronouns` removes the line. Names and pronouns follow vanilla nameplate visibility rules. See [current status](docs/CURRENT_STATUS.md), [verification](docs/VERIFICATION.md) and the [0.4.0 changelog](docs/releases/0.4.0/CHANGELOG.md).

Companion repositories: [The Last Council](https://github.com/Blunthorn-Modding/Chronicles-The-Last-Council), [The Quiet Below](https://github.com/Blunthorn-Modding/Chronicles-The-Quite-Below), and [Journey](https://github.com/Blunthorn-Modding/Chronicles-Journey). Historical design and migration notes are indexed in [`docs/README.md`](docs/README.md).

[Contribution workflow](CONTRIBUTING.md): use pull requests into `main` and delete merged branches.
