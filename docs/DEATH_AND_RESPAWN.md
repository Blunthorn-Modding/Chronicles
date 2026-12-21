# Death & Respawn

Open the Chronicle editor with **O**, select **Death & Respawn** in the main navigation, or use `/chronicle death`. The map's game master can pause play, enable Editing and choose its death rules.

## Settings

| Setting | Options | Default |
| --- | --- | --- |
| Default death outcome | Respawn, Spectator, Permanent death | Respawn |
| Death on sculk | Use default, Respawn, Spectator, Permanent death | Use default |
| Killed by another player | Use default, Respawn, Spectator, Permanent death | Use default |
| Respawn location | Player / role destinations, Vanilla respawn | Player / role destinations |

The default applies when no conditional rule matches. If both conditional rules match, the more restrictive outcome applies: permanent death, then spectator, then respawn. The sculk rule checks the blocks supporting the player's feet and ground-facing sculk veins. The kill rule includes direct attacks and player-owned projectiles. Players outside active participation and editors are outside the configured death rules. Vanilla hardcore still applies in hardcore worlds.

## Outcomes

- **Respawn.** Play continues through Minecraft's respawn flow. The authored destination option uses the existing player and role bindings, with a vanilla fallback. The vanilla option uses Minecraft's normal bed, anchor or world spawn handling.
- **Spectator.** The player keeps their participation assignment and becomes a spectator. A game master selects their name in Death & Respawn and confirms **Restore participation**. The player must be online, alive and still enrolled. Restoration uses their previous game mode.
- **Permanent death.** The character is excluded from further participation for this campaign run. They can spectate; replay starts a fresh run and clears Core's death records. The same rules persist with the map.

Minecraft still manages item drops, experience, the death screen and ordinary respawn. Existing scenario mechanics, such as fatal Council poisoning, retain their own consequences.

## Storage and extensions

`chronicle/death-policy.json` in the world save stores authoring settings. `chronicle/death-outcomes.json` stores the run's affected accounts. Chronicle replay archives the latter with the old run and preserves the former. A companion or data pack can extend the block tag `chronicle_core:permanent_death_sculk` to cover additional sculk blocks.
