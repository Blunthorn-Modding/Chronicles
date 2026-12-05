# Contribution rules

- Keep source in `src/main`; client-only code belongs in `src/client`; tests stay in test source sets.
- Do not commit secrets, worlds, build outputs, runtime logs, or generated caches.
- Use Java 21 and the pinned Minecraft/Fabric versions in `gradle.properties`.
- Run `./gradlew build` (Windows: `./gradlew.bat build`) before handoff.
- Do not deploy, alter EULA/authentication, publish remotely, or change machine-wide settings without explicit authorization.
- Preserve the brief, source documentation, and migration provenance. Historical docs may retain old monorepo paths or operational claims; current paths are repository-root relative.
