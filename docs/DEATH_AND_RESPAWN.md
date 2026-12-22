# Death

Open the Chronicle editor with **O**, select **Death** in the main navigation, or use `/chronicle death`. Pause play and enable Editing to change the default outcome or create, edit, reorder and delete rules. In **Affected players**, inspect recorded outcomes and restore temporary spectators.

## Settings

Rules are checked in displayed priority order. The first matching rule supplies the outcome; the default applies if none matches. Select **Add rule**, give it a name and outcome, and choose **All conditions** or **Any condition**. Each condition can select multiple alternative values using the searchable, paginated catalogue. Use **Move up** and **Move down** to set priority, including exceptions to permanent death. Players outside active participation and editors are outside the configured death rules. Vanilla hardcore still applies in hardcore worlds.

| Condition | Available values |
| --- | --- |
| Damage cause | Every registered damage type, with vanilla categories and installed mod damage types. |
| Attacker | Another player, self, any mob, player-owned mob, no responsible entity, or an exact entity type. |
| Recent attacker | Matching responsible entities within 1–60 active seconds, including the fatal attacker. |
| Region, dimension, biome | Saved Regions, available worlds and registered biomes. |
| Surface | A block or block tag supporting the player's feet, including ground-facing veins. |
| Status effect | A registered effect active at death. |
| Player role | A saved Core Player Role. |

Recent attacker evidence is held across pauses, expires during active play, and clears on disconnect, respawn or restart. Damage causes use the fatal Minecraft damage type; attacker matching uses the source's responsible entity, including projectile owners. Missing referenced registry values or map sites cannot match and are marked unavailable when editing the rule.

## Outcomes

- **Respawn.** Play continues through Minecraft's respawn flow, using player and role destinations with a vanilla fallback. Change destinations through Players and Player Roles.
- **Spectator.** The player keeps their participation assignment and becomes a spectator. A game master selects their name in Death → Affected players and confirms **Restore participation**. The player must be online, alive and still enrolled. Restoration uses their previous game mode.
- **Permanent death.** The character is excluded from further participation for this campaign run. They can spectate; replay starts a fresh run and clears Core's death records. The same rules persist with the map.

Minecraft still manages item drops, experience and the death screen. Affected player records retain the applied rule and fatal cause when available.

## Storage and extensions

`chronicle/death-policy.json` in the world save stores authoring settings. `chronicle/death-outcomes.json` stores the run's affected accounts. Chronicle replay archives the latter with the old run and preserves the former. Earlier sculk and player-kill overrides migrate in their original restrictive precedence order. The old global vanilla-only destination override is retired in favor of player/role spawn policies.

Core starts with ordinary respawn and no rules. Companions register their own scenario defaults using `DeathDefaults.register(scenarioId, policy)`. Only the selected packaged scenario's defaults seed a map with no saved death policy. Saved settings always win, and a new custom scenario starts with ordinary respawn unless its map has saved settings. Mod-specific damage types and block tags are supplied by their respective mods.
