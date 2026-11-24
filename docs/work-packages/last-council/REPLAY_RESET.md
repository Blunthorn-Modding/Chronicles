# Replaying the same Council world

Prepare replay lets an operator run The Last Council again on the same save. Start play opens another session in the existing campaign.

[Review the proposed reset screen](../../design/last-council-replay.html).

## Operator workflow

1. Use **Finish for now**, then open **Chronicle → Session → Prepare replay**. Turn off Building Mode and resolve any pending Chronicle operations first.
2. Select **Review reset** and confirm. Chronicle archives the current run and loads a fresh campaign in the open world. Players stay connected.
3. Choose the Chancellor, assign House representatives, and start session one.

The operator console can preview the action with `/chronicle session replay` and run it with `/chronicle session replay confirm`.

## State boundary

Keep terrain, builds and placed chest contents as they are. Carry forward authored regions, encounter definitions, location and lectern bindings, scenario content, lore and loot definitions, and character cards. When a file stores a binding alongside run history, carry forward the binding alone. The operator's normal Minecraft permissions continue to apply.

Each archive lives in `chronicle-replays/<replay ID>/previous-run` inside the save and contains the old run's private papers and political records. The new run starts before session one with an empty roster, Chancellor office, participation, role assignments, papers, election, ballots, agenda, treaties, conflicts, rebellions, realm relations, complications and delivery history. Flags use the scenario's starting values and other defined flags start Off.

Physical books and other player inventory contents carry forward. Old campaign book and banquet tokens have no authority in the new run. Players put in Spectator by poisoning or a Chronicle departure return to their previous play mode during the reset or on their next join if offline.

Preserve authored templates where the same feature also persists receipts. This includes region changes, events and chest definitions. Inspect pending operations before a reset. A run with unresolved operations needs reconciliation so its archive records the actual world outcome.

## Implementation and verification

Chronicle holds play on the server thread, checkpoints and closes its campaign services, then archives the old Chronicle directory and loads the prepared replacement. Minecraft, its world and the network stay open. If a failure interrupts the swap or load, Chronicle holds play and reports when a restart is required for recovery. An interrupted move reuses the same replay ID.

For in-game review, finish a run and confirm replay while players are connected. Check a build and chest contents, the council voting Region and both lecterns, and a previously authored Event. Assign a new Chancellor and cast, start session one, and check that the new papers appear. Confirm that an old ballot or treaty remains available in the archive and the new run starts with an empty record.

The dev.25 native smoke test confirmed replay through the Minecraft menu on the same client connection. It checked the retained chest contents and bindings and compared the archived cast and flag with the fresh campaign. It also generated a fresh world with the dev.23 Host JARs and config and verified that the server returned the exact 16 agreed Houses.
