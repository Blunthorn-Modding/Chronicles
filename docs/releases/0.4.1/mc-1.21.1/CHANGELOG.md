# Chronicle Core 0.4.1 for Minecraft 1.21.1

- Backport the existing authoring, character cards, pronoun nameplates, countdown, death rules, villager trades and shared campaign services to Fabric 1.21.1.
- Use the 1.21.1 input, rendering, hunger, teleport and NBT APIs while retaining strict saved-data validation.
- Add `versions/1.21.1` and `versions/1.21.10` Gradle targets with shared source and isolated API overrides.
- Keep the mod version at **0.4.1** on both Minecraft targets. Companions retain the exact Core **0.4.1** requirement.

Requires **Minecraft 1.21.1**, **Fabric Loader 0.19.5+**, **Fabric API 0.116.19+1.21.1** and **Java 21+**. Use the Minecraft-qualified jar for every installed Chronicle mod.

Use a fresh 1.21.1 world or a verified 1.21.1 backup. Downgrading 1.21.10 worlds is unsupported. Create/NeoForge integration, full campaign-group play and production-map acceptance are outside this Fabric port's verification.
