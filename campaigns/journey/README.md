# Chronicle Journey development setup

Build with `gradlew.bat --offline --no-daemon :campaigns:journey:build` from the repository root using the workspace's Java 21 and Gradle cache. The remapped Journey jar is under `campaigns/journey/build/libs`. Use it with matching Chronicle Core and Fabric on a disposable test instance.

If the test server has several scenarios installed, use `{"schema":1,"scenarioId":"chronicle_journey:scenario"}` in `config/chronicle/scenario-selection.json`. Use a fresh Journey save. Chronicle records the chosen scenario in the save when it starts.

Create landing Points using Core's Locations editor. Get each Point's ID, dimension and revision from the stopped save's `chronicle/authoring.json`. Copy the example below to `chronicle/journey.json` in the same save with the server stopped. Replace the illustrative dimension keys, Point IDs and revisions with those of your test map.

```json
{
  "schema": 1,
  "destinations": [
    {"id":"sky_dock","label":"Sky Dock","dimension":"minecraft:overworld","landingPoint":"dock_landing","pointRevision":1},
    {"id":"verdant_isles","label":"Verdant Isles","dimension":"journey:verdant_isles","landingPoint":"isles_landing","pointRevision":2}
  ],
  "routes": [
    {"id":"to_isles","from":"sky_dock","to":"verdant_isles","costs":[{"item":"minecraft:coal","count":16}]},
    {"id":"to_dock","from":"verdant_isles","to":"sky_dock","costs":[{"item":"minecraft:coal","count":12}]}
  ]
}
```

Open **Game setup → Journey expedition** as an operator after startup. It reports the configured route count, unknown cost items, world availability and landing Point validity. It checks the current Core Point revision each time the status is requested. Recheck a Point after moving it and update the Journey configuration on the next stopped edit. Fix parse errors using the server log. Routes are directional and each listed cost is a positive item count. An empty `costs` list defines a free route. Empty destination and route lists allow an initial setup with no routes.

Use `/chronicle journey inspect <route> <region>` as an operator to check a candidate vessel. The region must belong to the route's source world. Quote IDs containing a colon. Journey translates the Region by the difference between the two landing Points, rounded down to their block positions. The check covers up to 4,096 cells, requires both footprints already loaded and clear of entities, and refuses blocks in the landing footprint. It reconstructs supported block entity data in memory at the new coordinates, including chests and lecterns. The vessel and cargo stay where they are. [Implementation plan](../../docs/JOURNEY_IMPLEMENTATION_PLAN.md)

Operators can also prepare one durable draft. These commands work from the server console or in-game with operator permission level 2.

| Command | Result |
| --- | --- |
| `/chronicle journey transfer prepare <route> <region>` | Inspects both footprints and saves their evidence. Returns the draft ID. |
| `/chronicle journey transfer status` | Shows the pending ID and route, including after a restart. |
| `/chronicle journey transfer verify <id>` | Checks the configured route and both loaded footprints against the saved evidence. If cargo, the Region, the landing or the startup configuration changed, prepare a new draft after reviewing the difference. |
| `/chronicle journey transfer discard <id>` | Clears exactly that draft so a new one can be prepared. |

Preparation records snapshots in `world/chronicle/journey-transfer.bin`. Treat the file as private world data because it includes cargo and book contents. If the journal is damaged, preserve it and check the server log. There is one draft per campaign. Changes after preparation can make the draft stale.

## Unoccupied transfer pilot

Use a disposable dedicated server with `-Dchronicle.journey.enableUnoccupiedTransfer=true`. The pilot requires a Journey-only instance with an inactive or paused session, Building Mode off, no players or saved player data, and no bound Core chests, map assignments or saved Areas. Use loaded, empty landing footprints and supported vanilla blocks such as planks, logs, stone, glass, plain chests, barrels and lecterns. Passenger travel and managed lore are outside this pilot.

1. Prepare the move with `/chronicle journey transfer prepare <route> <region>`. For a paid route append the absolute `x y z` of a single chest or barrel inside the source Region. The quoted cost comes from plain item stacks in that container in slot order. Other contents and items with custom components are preserved.
2. From the server console run `chronicle journey transfer commit <id>` after reviewing the quote. The server checks the draft again, saves its commit stage, and keeps player connections out until the move is complete.
3. Run `chronicle journey transfer resume <id>` to place and save the vessel at the destination with the quoted cost removed. The source stays in place under the hold until this save succeeds.
4. Run `chronicle journey transfer resume <id>` again to verify the saved destination and clear the source. The command records the final location and releases the hold. After a restart, use `status` to find the same ID and checkpoint. A conflicting block or inventory stops recovery without guessing which version to keep.

For a return trip, author a Region in the destination dimension matching the actual arrival footprint. Prepare the return route from that Region. The pilot tracks one vessel and validates the next source against the last arrival.

Operators can preview live boarding with `/chronicle journey boarding <region>` while the vessel Region is loaded. It lists who travels and who stays ashore, plus occupants who need to clear the vessel first. Offline crew are checked against saved positions and listed by account ID. The crew may confirm a split under the accepted gameplay policy. The current command previews the roster, and applying it to passenger travel requires the live arrival and reconnect stages.
