# Chronicle Core

Chronicle Core is the shared Fabric runtime and authoring foundation for Chronicle companions.

- Minecraft 1.21.10, Fabric Loader 0.19.5, Fabric API 0.138.4+1.21.10, Java 21.
- Version: `0.3.4-split.1` (local migration prerelease; not a published release).
- Source: `src/main` (common/server), `src/client` (client-only), tests under `src/test`.
- Build: `./gradlew build` or Windows `./gradlew.bat build`.
- Optional helper: `.\dev.ps1 -Task build -Offline`.

Core is installed separately by companions. It is not bundled into them. Publish locally with `.\gradlew.bat publishMavenJavaPublicationToWorkspaceRepository`; the default repository is `../packages/maven`, overridable with `-Pchronicle_maven_url=file:///...`. Coordinates are `io.github.chronicle:chronicle_core:0.3.4-split.1`.

Companion repositories: [The Last Council](https://github.com/Blunthorn-Modding/Chronicles-The-Last-Council), [The Quiet Below](https://github.com/Blunthorn-Modding/Chronicles-The-Quite-Below), and [Journey](https://github.com/Blunthorn-Modding/Chronicles-Journey). Historical design and migration notes are indexed in [`docs/README.md`](docs/README.md).

[Contribution workflow](CONTRIBUTING.md): use pull requests into `main` and delete merged branches.
