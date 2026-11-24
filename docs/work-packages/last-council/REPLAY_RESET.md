# Replaying the same Council world

The requested reset leaves the map as it stands after the game and clears the campaign's progress and assignments. Start play currently opens another session in the same campaign. For a fresh run today, use a copy of the prepared starting save. The dev.23 Host pack includes one.

[Review the proposed reset screen](../../design/last-council-replay.html).

## Operator workflow

1. Finish play. Open **Chronicle → Session → Prepare replay**.
2. Review what the next run starts with. The confirmation lists the map, bindings, and authored content carried forward. It also lists the records archived from this run.
3. Confirm and close the world or stop the server. When you reopen the same save, Chronicle applies the reset before loading campaign records. Choose the Chancellor, assign House representatives, and start the first session of the new run.

## State boundary

Keep terrain, builds and placed chest contents as they are. Carry forward authored regions, encounter definitions, location and lectern bindings, scenario content, lore and loot definitions, and character cards. When a file stores a binding alongside run history, carry forward the binding alone. The operator's normal Minecraft permissions continue to apply.

Archive the finished run. Clear the campaign phase and counter, outcomes and progression, roster and Chancellor, participation and role assignments, assigned papers, knowledge and needs, election and ballots, motion history and agenda, treaties, conflicts, rebellion and visits, foreign relations, complication draws, banquet claims and run-specific delivery history. Start the new run before session one. Use the authored initial flag values if available. Treat old political papers as mementos and invalidate run-specific gameplay tokens. Review how the scenario releases players made spectators by an elimination or departure without changing unrelated Minecraft player data.

Preserve authored templates where the same feature also persists receipts. This includes region changes, events and chest definitions. Inspect pending operations before a reset. A run with unresolved operations needs reconciliation so its archive records the actual world outcome.

## Implementation and verification

Introduce a reset plan with an explicit manifest of preserved and archived paths. For mixed files, prepare and validate replacement content through the existing codecs. Apply under the stopped save's exclusive lock. Record the planned archive and new run identity before publishing replacements, with recovery for interruption between steps.

Verify a finished save containing a cast, ballot, treaty, rebellion, realm status and triggered event. Compare terrain and authoritative authoring content before and after. Check that house assignment, session one and a new draw work in the same save. Test an interrupted reset, a second replay, and a refused reset while the world is running.
