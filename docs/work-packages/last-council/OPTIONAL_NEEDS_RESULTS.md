# Optional needs review build

Last Council `0.2.0-dev.22` runs on Minecraft `1.21.10` with Chronicle Core `0.2.0-dev.20` in the supplied review packs.

On the first play session, the new profile draws one House entry, one general secret and two goals for each assigned House. The lower of the two secret limits sets the maximum severity for an extra concern. The draw checks offers from other Houses after applying the facts in their selected entries. If an eligible need exists, the draw picks one by weight. It appears in private House information and in the requested House information book.

The source catalogue can edit the needs pool, secret limits and resource rules before papers are issued. The bundled roster starts empty so the draw uses the people assigned for the review. The Chancellor remains set up in the Host pack.

## Verification

- The final Gradle build passed all 251 Last Council tests. Coverage includes split pools, scarcity, eligibility, source round trips, saved concerns, late enrollment and recipient-specific paper copies.
- The 149 workspace Python tests passed. The content generator reproduced the bundled profile from the workbook.
- A dev.22 Fabric server issued exactly one Medium need from caps Severe, Medium and Severe using grain offered by another House. The fixture imported a dev.21 configuration with the old chance set to zero. A House with a None cap and a House without a suitable entry received no need. Restart preserved the issued papers byte for byte.
- The dev.21 native export and import run covered profile restart, empty and legacy profile initialization and private cast data. Dev.22 tests cover reading the old optional-needs settings and exporting the updated format.
- Both `.mrpack` archives passed integrity checks. Each embeds the tested Last Council JAR. The Host pack contains the review map and revised profile.

## Multiplayer review

1. Import the Host and Player packs as new instances. Open the Host world and share its e4mc address with the guests.
2. Before play, inspect **Game setup → Source catalogue**. Try editing an optional need, a secret limit and the goal count. Confirm that Knowledge offers an enable switch.
3. Assign the actual participants to Houses and start play. Check the two secret entries and configured number of goals. Look for **Current concern** under **My house → House information**. A House gets one concern if all its secrets allow it and a suitable need is available in the cast.
4. Compare the recipient views and request a House information book. Reopen the world and check that the papers and any concern are the same. During play, check whether the concern helps start negotiations while leaving room for the House’s political goals.
