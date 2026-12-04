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
