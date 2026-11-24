# Optional needs review build

Last Council `0.2.0-dev.21` runs on Minecraft `1.21.10` with Chronicle Core `0.2.0-dev.20` in the supplied review packs.

On the first play session, the new profile draws one House entry, one general secret and two goals for each assigned House. The lower of the two secret limits sets the maximum severity for an extra concern. The draw checks offers from other Houses after applying the facts in their selected entries. The default chance is 50%, adjustable in the source catalogue. A compatible concern appears in private House information and in the requested House information book.

The source catalogue can edit the needs pool, secret limits and resource rules before papers are issued. The bundled roster starts empty so the draw uses the people assigned for the review. The Chancellor remains set up in the Host pack.

## Verification

- The final Gradle build passed all 250 Last Council tests. Coverage includes split pools, scarcity, eligibility, source round trips, saved concerns, late enrollment and recipient-specific paper copies.
- The 149 workspace Python tests passed. The content generator reproduced the bundled profile from the workbook.
- A disposable Fabric server running the exact review JAR issued 32 unique secret entries for 16 Houses. At a 100% test chance it drew seven eligible concerns. Every concern had an effective supplier in another House. The committed cast was byte-identical after restart.
- A native client and server run exported and imported the new source format, restarted the imported profile and preserved its edits. It also checked empty and legacy profile initialization, omission of private cast data from exports, and refusal to reseed missing initialized files.
- Both `.mrpack` archives passed integrity checks. Each embeds the tested Last Council JAR. The Host pack contains the review map and revised profile.

## Multiplayer review

1. Import the Host and Player packs as new instances. Open the Host world and share its e4mc address with the guests.
2. Before play, inspect **Game setup → Source catalogue**. Try editing an optional need, a secret limit and the goal count. Use 100% during review if you want to increase the chance of an eligible draw.
3. Assign the actual participants to Houses and start play. Check the two secret entries and configured number of goals. Look for **Current concern** under **My house → House information**. Some Houses will have no suitable concern even at 100%.
4. Compare the recipient views and request a House information book. Reopen the world and check that the papers and any concern are the same. During play, check whether the concern helps start negotiations while leaving room for the House’s political goals.
