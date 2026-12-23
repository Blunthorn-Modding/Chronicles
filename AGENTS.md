# Contribution rules

- Keep shared source in `src/main`, client code in `src/client` and tests in `src/test`. Minecraft API overrides belong under `versions/<minecraft>/src` with identical source-set paths.
- Do not commit secrets, worlds, build outputs, runtime logs, or generated caches.
- Use Java 21 and the pinned Minecraft/Fabric versions in `versions/<minecraft>/gradle.properties`.
- Run `./gradlew build` (Windows: `./gradlew.bat build`) before handoff.
- Do not deploy, alter EULA/authentication, publish remotely, or change machine-wide settings without explicit authorization.
- Preserve the brief, source documentation, and migration provenance. Historical docs may retain old monorepo paths or operational claims; current paths are repository-root relative.
- Merge changes into `main` through GitHub pull requests; do not push or merge directly to `main`. After a PR merges, delete its source branch and prune stale local remote-tracking refs. Preserve branches with unmerged work.

- One root `mod_version` applies to every Minecraft target. Build both supported targets with `gradlew build`; use `gradlew :1.21.1:build` or `:1.21.10:build` for a focused check. Keep Core Maven dependencies qualified by Minecraft version.
