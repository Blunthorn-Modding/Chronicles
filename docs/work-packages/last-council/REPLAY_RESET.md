# Replaying the same Council world

Prepare replay lets an operator run The Last Council again on the same save. Start play opens another session in the existing campaign.

[Review the proposed reset screen](../../design/last-council-replay.html).

## Operator workflow

1. Use **Finish for now**, then open **Chronicle → Session → Prepare replay**. Turn off Building Mode and resolve any pending Chronicle operations first.
2. Select **Review reset** and confirm. The session stays closed once the request is saved.
3. Close the world or stop the server. Reopen the same save, choose the Chancellor, assign House representatives, and start session one.

The operator console can preview the action with `/chronicle session replay` and schedule it with `/chronicle session replay confirm`.

## State boundary

Keep terrain, builds and placed chest contents as they are. Carry forward authored regions, encounter definitions, location and lectern bindings, scenario content, lore and loot definitions, and character cards. When a file stores a binding alongside run history, carry forward the binding alone. The operator's normal Minecraft permissions continue to apply.

Each archive lives in `chronicle-replays/<replay ID>/previous-run` inside the save and contains the old run's private papers and political records. The new run starts before session one with an empty roster, Chancellor office, participation, role assignments, papers, election, ballots, agenda, treaties, conflicts, rebellions, realm relations, complications and delivery history. Flags use the scenario's starting values and other defined flags start Off.

Physical books and other player inventory contents carry forward. Old campaign book and banquet tokens have no authority in the new run. Players put in Spectator by poisoning or a Chronicle departure return to their previous play mode on their next join.

Preserve authored templates where the same feature also persists receipts. This includes region changes, events and chest definitions. Inspect pending operations before a reset. A run with unresolved operations needs reconciliation so its archive records the actual world outcome.

## Implementation and verification

Chronicle applies the request under the Minecraft save lock before the gameplay services open their records. It prepares the new state, archives the old Chronicle directory and publishes the prepared replacement. A restart can complete an interrupted move using the same replay ID.

For in-game review, finish a run, confirm replay, and reopen the world. Check a build and chest contents, the council voting Region and both lecterns, and a previously authored Event. Assign a new Chancellor and cast, start session one, and check that the new papers appear. Confirm that an old ballot or treaty remains available in the archive and the new run starts with an empty record.
