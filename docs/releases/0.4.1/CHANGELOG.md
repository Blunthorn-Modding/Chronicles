# Chronicle Core 0.4.1

## Villager trading

- Configure trades by profession and level in Game setup → Villager trades. Add, edit, remove or restore trades and choose the number of offers per level.
- Rebuild existing villagers' unlocked trade offers on their next interaction while preserving their level and experience. Trade pools are included in scenario content exports.

## Public countdown

- Operators and authorized game masters can press **U** to set, replace or stop a countdown displayed at the top of every player's screen.
- The countdown follows occupied active play, pauses with the session or Building Mode, and persists across a clean restart. It can be used for meetings, voting, recesses or session length.
- Companion mods can open the shared countdown controls.

## Death and respawn

- New **Death** page in the Chronicle editor. Set a default outcome of Respawn, Spectator or Permanent death and create ordered conditional rules.
- Combine damage causes, recent attackers, surfaces, regions, dimensions, biomes, effects and player roles. Choose whether all or any conditions must match.
- Review affected players and restore temporary spectators. Permanent death removes the character from active participation for that run.
- Companion scenarios register their own editable default rules. Standalone Chronicle uses ordinary respawn. Saved map policies take precedence, and previous death settings migrate.
- Player and role respawn locations remain supported, including Journey ship destinations and vanilla Hardcore behavior.

## Compatibility

Minecraft Java 1.21.10, Fabric Loader 0.19.5+, Fabric API and Java 21+. This release pairs with The Last Council 0.4.1, The Quiet Below 0.2.1 and Journey 0.1.1. Install matching versions on the server and clients. Back up played saves and configuration before upgrading.
