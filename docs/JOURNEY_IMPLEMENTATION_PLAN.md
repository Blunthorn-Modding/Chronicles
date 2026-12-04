# Chronicle Journey implementation plan

Journey is a shared expedition through prepared worlds. The crew moves the same editable, damageable ship, spends physical supplies, discovers routes in-world, and can fail. The server keeps one campaign across all destinations. Multiple trips can happen in one play session. Section 16 of the design brief supplies the numbered acceptance scenarios. [Journey design brief](CHRONICLE_JOURNEY_DESIGN_BRIEF.md)

Development lives in the `Chronicles-journey` worktree on `feat/chronicle-journey`. Use disposable maps and loopback fixtures for verification. The existing workspace deployment command targets the shared Quiet Below installation. Journey needs its own packaging and fixture entry points before runtime distribution. [Workspace tooling](../scripts/workspace.py)

## Work sequence

| Work | Scope and dependencies | Completion evidence |
| --- | --- | --- |
| J-01 Dependencies and authoring foundation | Establish candidate mod artifacts and test them on the current pins. Add `campaigns/journey` as an opt-in scenario using existing Core selection. Load a bounded graph from the campaign save and validate routes, exact item costs, destination dimension keys and revisioned Core Points. Expose status to operators in Game setup. | Module builds. Bad configuration is rejected with a usable reason. Setup checks identify missing/stale Points and unavailable worlds without loading terrain. Quiet Below, Last Council and Core-only startup still work independently. |
| J-02 Live ship relocation | Use Core's Region geometry, inventory encoding, world policy and hold patterns. Add dedicated live-state capture and a durable transfer coordinator. Begin with two disposable worlds, one vessel and translation at the same orientation. Cover block state, supported block entities, chest slots, lectern books, safe player placement and ship-owned bindings. | Round trip preserves damage, edits, signs, chests and books, with one accessible ship and no overwritten builds. Fault injection proves restart handling at each durable boundary. Covers scenarios 1–3 and 11. |
| J-03 Physical readiness and departure | Journey owns component patterns, readiness thresholds, route rules and allowed stores. Resolve exact slot debits deterministically and revalidate the confirmed quote as part of the transfer. Reuse trusted Core Events for discoveries. Author incidents as supported effects and measure readiness from the resulting live blocks. | Broken component blocks travel until repaired. Costs reflect real inventory, stale quotes require a new confirmation, and an interrupted move charges once. Covers scenarios 4, 5, 7, 8 and 13. |
| J-04 Navigation and authoring UI | Review the in-world navigation table and the operator setup flow before adding Journey client screens. Extend typed Core conventions and use server-filtered chart data. Show exact supplies, destination, readiness, blockers and included passengers. | Matching clients at normal and compact sizes can discover and use multiple routes in the same session. Undiscovered nodes, edges and intelligence are absent from ordinary client payloads. Covers scenarios 6–8. |
| J-05 Campaign rehearsal | Rehearse a prepared archipelago, revisits, a missed clue and a failed expedition. | Verify scenario 12 on the exact Multiworld pin. Run and record the active scenarios, including the configuration exercise for a sailing ship. |

Dependency research and disposable fixture preparation can run independently. Coordinate schema, save ordering, reservation policy and public data rules before implementing code that relies on them.

## Dependency checks

The baseline is Minecraft 1.21.10, Fabric Loader 0.19.5, Fabric API 0.138.4 and Java 21. The Multiworld runtime fixture uses Fabric release `1.13.1` (`18yokD8a`) and iCommon API `107` (`XFU1r2i5`). Both official bundles are checked against the Modrinth SHA-512 digests by the runner. Journey resolves the resulting dimensions through Minecraft's registry. Use a disposable server to verify configured arrival Points, storage and restart behavior. Per-world difficulty and game rules require separate checks. [Multiworld 1.13.1](https://modrinth.com/mod/multiworld/version/18yokD8a) · [iCommon 107](https://modrinth.com/mod/icommon/version/XFU1r2i5)

The runner seeds a legacy-layout `journey:probe` world under `world/dimensions/journey/probe` and its Multiworld configuration under `config/multiworld/worlds/journey`. The dimension registers under the same key on restart. The fixture explicitly refreshes its chunk ticket because the managed dimension did not restore it during the first restart test. Account for other configured save layouts when backing up a real expedition. [Multiworld 1.11 release notes](https://modrinth.com/mod/multiworld/version/1.11)

On 4 December 2026 the organizer deferred Immersive Aircraft. Smaller craft, their docking and their transfer checks return to scope only if the organizer reopens that work. The block-built expedition airship remains the main vessel.

## Configuration and runtime authority

J-01 uses mod ID `chronicle_journey` and scenario ID `chronicle_journey:scenario`. The existing scenario selection marker establishes campaign identity. `world/chronicle/journey.json` is the organizer's startup configuration. Schema 1 contains `destinations` and `routes`. Each destination pins a stable ID, display name, server dimension key, and Core landing Point ID and revision. Each directed route pins its own ID, endpoints and exact item counts. Edit the file with the server stopped. Refer to the sample and setup instructions in the Journey module. [Journey setup](../campaigns/journey/README.md)

Later slices add versioned fields for the vessel, discovery conditions, readiness and authorization. Keep one live world-owned state for canonical vessel location, committed travel, discoveries and pending operation evidence. Portable exports can contain authored content and stable IDs. Live cargo, receipt identities and private knowledge stay with the save. Keep existing scenario readers and add explicit migrations as persisted schemas evolve. Treat a stopped backup of all managed dimensions and the campaign save as one restore unit.

## Transfer contract to prove in J-02

J-02a inspects a live vessel and its translated landing footprint using a configured route and an existing Core Region. The operator command checks dimension and Point pins, loaded chunks, occupancy and bounded block entity reconstruction. It keeps the template capture limits and uses a separate live-data path for lecterns. Inspection is read-only and its result is a momentary observation. The following stages require a separate durable operation and fresh checks after reservation.

J-02b saves one prepared draft in `world/chronicle/journey-transfer.bin` using Core's atomic file and snapshot codecs. The bounded, checksummed record carries an operation ID, route ID, fingerprint of the startup route configuration, original vessel snapshot, original landing snapshot and proposed landing snapshot. Saved geometry carries exact Region revision and coordinates. Cargo is captured before any route debit. On restart the draft can be reviewed and verified by ID against fresh live evidence. Preparation grants no footprint reservation or authority to write terrain. Discard requires the exact draft ID and clears only this uncommitted record. A damaged or externally modified journal is preserved and blocks journal actions.

J-02c implements the first native world-write coordinator for an opt-in empty dedicated fixture. A persisted `PLACING` checkpoint blocks player admission and holds Core gameplay. Each console `resume` verifies both footprints and accepts only exact before/after cells. Destination placement and a flushed save precede `RETIRING`. The next resume verifies that saved destination, then clears and saves the source before `COMPLETE`. The journal holds the latest vessel footprint. Moves with passengers, bound Core data or managed lore require additional evidence and runtime support.

The pilot also supports a paid route quoted against one explicitly chosen onboard chest or barrel. The debit affects the destination snapshot. The source remains untouched until the destination is saved and verified. The journal pins the source container cell and the quoted result so recovery can use that result without charging twice. This starts J-03 without introducing component readiness or a crew navigation interface.

1. Prepare one immutable operation with source and destination footprint evidence, ship and route revisions, included roster, binding changes and exact pre/post cargo. Refuse missing dimensions, unloaded terrain, occupied landings, overlapping or unsafe footprints, unsupported state and stale requests before effects.
2. Reserve both footprints and acquire the Core runtime hold before mutation. Keep the reservation effective across login, interaction, chunk unload and restart. If the reservation cannot make both copies inaccessible during recovery, the operation must fail before world writes.
3. Use a staged forward operation. Save and verify the destination with post-debit cargo under reservation. Save source retirement without drops. Checkpoint player moves and binding updates against the same immutable intent. Then publish the new canonical location and travel receipt, deliver committed Events and release the hold. Exact stage ordering is conditional on the native save and reservation proof. Prove each world and player save separately.
4. On restart compare observed state with pinned before/after evidence and finish the same operation only when the evidence agrees. An unrecognized result keeps the hold and identifies the failing footprint, inventory, player or binding for operator review. A failed preflight leaves both worlds and inventories untouched. A committed transfer never recharges, regenerates cargo or resets the session.

Keep the initial supported-state list explicit. The pilot covers ordinary chests and lecterns. Furnaces, managed lore, transient state, cross-boundary structures and modded blocks each require their own relocation proof. The first passenger fixture should include a disconnect and a failed destination save. Confirm orientation changes, ship expansion and maximum footprint separately.

## First live crew review

The next step replaces the empty-server restriction with a frozen departure roster and safe arrival positions. The boarding rule affects how the story handles an absent player and what the transfer must prove.

| Policy | What players will experience |
| --- | --- |
| All enrolled crew must be online and aboard | Departure shows who is missing and waits for them. The first playable version can move one agreed roster together. |
| The ship can leave crew ashore | The confirmation names who stays behind and explicitly acknowledges the split. An offline player who logged out aboard needs safe reconnect handling before the ship can move. |

In both cases, a player who disconnects after the move commits keeps their arrival entitlement. The live test needs to verify that player placement and cargo reconcile exactly once after a restart. A successful transfer should preserve the current play session across dimensions.

## Verification commands

Use the portable toolchain from `scripts/workspace.py`. Run `gradlew.bat --offline --no-daemon :campaigns:journey:build` for the focused build and `gradlew.bat --offline --no-daemon build` for all-module checks. After building matching Core, Journey and Quiet Below jars, run `python scripts/journey_inspection_smoke.py` for the disposable vanilla fixture. Add `--multiworld-dir <folder>` with the two verified bundles to run the same checks against a managed dimension. The fixture covers stale Points, occupied or unloaded landings, a fuel quote, a round trip, and recovery after abruptly stopping the server at a saved checkpoint. Inspect actual UI frames and private client projections in J-04.
