# Core 0.4.0 Modrinth upload

This is manual release preparation. The public Core project is **Chronicle**, slug `chronicles`, project ID `1IxL1QzA`: https://modrinth.com/mod/chronicles. Do not create another Core project under the unused `chronicle-core` slug.

- Version number: **0.4.0**; version title: **Chronicle Core 0.4.0**.
- Release channel: **Beta**; loader: **Fabric**; Minecraft: **1.21.10**.
- Environment: **Client and server** (`client_and_server`). Java **21+**, Fabric Loader **0.19.5+**.
- Primary file: `chronicle_core-0.4.0.jar` from the final prepared release directory.
- Paste [CHANGELOG.md](CHANGELOG.md) into this version's changelog.
- Required dependency: Fabric API (`P7dR8mSH`); the tested version is **0.138.4+1.21.10**.
- Optional: Simple Voice Chat **1.21.10-2.6.22** or compatible later 1.21.10 build. FancyMenu/SpiffyHUD remain optional client integrations with their own dependencies and notices.
- Original project license: **MIT**. Keep `LICENSE`, `NOTICE` and the included Apache-2.0 SnakeYAML Engine license; Core includes that library as its approved nested jar.
- Source: https://github.com/Blunthorn-Modding/Chronicles
- Issues: https://github.com/Blunthorn-Modding/Chronicles/issues

Upload Core first. Record its actual Modrinth **version ID**, then select that exact version as the required Core dependency for each companion upload. The version ID is assigned by Modrinth; preparation must not invent it. No third-party mod jars belong in this release's attachments.

The prepared workspace package is `releases/modrinth-2026-12-19/`. Check its manifest and SHA-256/SHA-512 checksums before upload. After publication, compare the hosted jar hash and retain the actual version URL/moderation state. This guide and the package are not an upload receipt. Existing saves and released artifacts are preserved; review the changelog's acceptance limits before upgrading a played world.
