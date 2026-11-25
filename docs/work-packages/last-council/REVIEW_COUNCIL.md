# Council review - development build 0.2.0-dev.18

Current review build: **0.2.0-dev.18**, matching e4mc [Host](../../../../client/Chronicle-Last-Council-0.2.0-dev.18-e4mc-Host.mrpack) / [Player](../../../../client/Chronicle-Last-Council-0.2.0-dev.18-e4mc-Player.mrpack) packs. See [automatic Voice rooms](LC10_RESULTS.md), [rebellion and Region access](LC06_RESULTS.md), [foreign affairs](LC05B_RESULTS.md) and [conflicts/typed agreements](LC05A_RESULTS.md). No dedicated local review server is running. Human multiplayer acceptance remains deferred.

## Voice room review

1. Import matching dev.18 Host and Player packs. Both reference the official Simple Voice Chat runtime; only the Host opens the bundled world. Each person must establish a working voice connection. An e4mc game address alone is not a tested Simple Voice Chat UDP relay.
2. Pause play and enable Editing. In **Regions**, select or create a room, then **Choose subtypes > Voice room > Apply**. The group is created automatically, including while the room is empty. Configure a second non-overlapping room if desired. No group picker or manual group creation is needed.
3. With two people and microphones, check same-room conversation, inside/outside isolation in both directions, adjacent rooms, fast entry/exit, reconnect and teleport. Leaving returns to proximity voice. Membership continues during paused play and Building Mode. Doors do not change a Region boundary.
4. Cancel an unsaved checkbox change; reopen to confirm it did not apply. Disable the subtype to remove its group. Disable before changing/deleting the Region bounds. Debug shows group status/member count; ordinary view remains concise. Restart the Host and confirm the enabled rooms reconstruct automatically.
5. Outside rooms, ordinary manual groups should still work. Inside a room, manual join/leave/create cannot bypass room membership.

Automated evidence covers real native clients and the public server API, including interrupted authorization and restart; it does not certify microphone intelligibility or remote UDP delivery.

## Rebellion review

1. Import matching fresh Host and Player packs; only the Host opens the bundled world. Assign a separate Chancellor and participating House representatives, as before.
2. While paused with Editing enabled, create an outside Point at **7.5,65,0.5** using Locations. The platform ends at x/z 8. In Regions, select the Council Region, enable Region access through Choose subtypes and choose that Point. Configure the safe exit before inviting guests into the guarded Region. Then turn Editing and Building Mode off and resume play.
3. A House opens **My house > Rebellions**, declares a faction or joins one, and confirms. It must be ejected safely and lose Council rights while remaining a participant. Creative/Spectator do not bypass the boundary. `/chronicle council rebellions` opens the same public registry. An open ballot must prevent new membership changes.
4. From proceedings, the Chancellor uses **Allow visit** for a rebel House. It may enter once; leaving ends that visit. Its Council rights remain absent. Reconnect while inside and then after leaving to check the distinction.
5. Propose **Reinstate Houses**, choose the named rebels and pass its fixed two-thirds vote. Closing restores those exact memberships and palace access. Failed/void results do nothing. A previously withdrawn candidate does not rejoin an already locked succession.
6. Reopen the public registry after changes/recovery to inspect history. Do not remove journal files to simulate a reset; use a new clean world for another complete scenario.

The automatic four-client checks exercise movement, mounts, camera, dimension commands, respawn, visits, three restarts and interrupted reinstatement recovery. They do not certify physical portals, a final palace map, human negotiation or voice audibility. Complication and treaty group reviews remain pending.

## Earlier review checkpoints (historical)

**9 November follow-up:** the available review looks good to the owner. Human complication/recess/Regency testing with a larger group is explicitly deferred and remains an acceptance task. It does not block development. Dev.7 repairs the pool frame/footer, adds reusable pool/settings export/import and implements the initial treaty ceremony. Review deliveries are e4mc Host and Player only.

Use a fresh import of the matching **e4mc Host** and **Player** packs in `../client`. The Host pack contains a clean review world; the Player pack joins it. Only one person opens the bundled world. Open to LAN with commands disabled for guests and share the e4mc address. Voice chat is omitted. No separate local-server/plain pack is provided.

SchinderRenge is preset as Chancellor, without a House. Operators may otherwise play a House; only the appointed Chancellor controls proceedings. The old world in your existing launcher profile is not overwritten. To retain that played world, update **both** Core and Last Council to matching dev.7 jars after closing Minecraft, removing their older versions first. Back up that profile before testing a development update.

## Setup

1. Pause play, enable Editing, then use **Players > House & papers** to assign an unused House to each online reviewer. Existing committed papers now permit adding a previously unassigned character without changing anyone else's papers. Existing assignments cannot be reassigned. After Regency starts, late entrants may be voters but cannot become new crown candidates.
2. Each House player joins participation with `/chronicle players join`. Creative is allowed. Turn Editing off and start/resume play. First play issues papers automatically. The Chancellor cannot also represent a House.
3. Voters stand inside the central Council Region: x/z -5..5, y 64..80. The motion lectern is at 0,65,4; the separate treaty lectern is at0,65,2. I opens Chancellor proceedings; R opens the current ballot; both are rebindable.

## Bundled review

- Open **Events > Event pools**. Create a pool, add existing manual once-only Events through the picker, change weights, save and reopen. Possible entries are visible; upcoming selections and timing never are. Definitions require paused/stopped play with Editing enabled.
- Open **Game setup > Council complications > Configure complications**. The defaults are two interruptions over meetings 1/2/3, 5-25 active Council minutes after opening, five-minute spacing. Zero disables them. Timing and declared meetings can be edited before the first meeting opens.
- For a short functional test, set total 2, meeting 1 only, earliest/latest 1 minute and spacing 0 before opening the meeting. The default configuration remains the approved 5-25/five-minute setup in a fresh pack. Resolve/defer the prepared motions, then request Regency early: one complication must arrive and Council must recess, while the world stays active. Resume and request again for the second. A meeting-close request has the same protection. The normal default's pacing needs real play review separately.
- While paused and Editing after scheduling has started, remove a future meeting under **Meetings**, then confirm **Cancel future...**. Future obligations redistribute without exposing their allocations. Removing every future opportunity needs a reason and leaves a durable undelivered record. Current/claimed interruptions cannot silently disappear.
- Keep proceedings open while others vote. Progress updates automatically. Secret ballots give only the Chancellor anonymous submitted counts, and ordinary players no secret turnout or choices. The live ballot now omits the requested explanatory cards, retaining centered heads, actual choices and immutable confirmation.
- Opening and closing a Council meeting should announce it to every player once. Polling, refused retries and reconnecting must not repeat it. Public motion history, void replacements, locked Regency slates and the Creative text-entry key guard retain the previous review behavior.


The next gate is this bundled native UI and interruption/recess/pacing review. Use two participating House players plus the separate Chancellor for Regency. [LC08_IMPLEMENTATION.md](LC08_IMPLEMENTATION.md) records tests, storage and omissions. Reusable pool/settings export and the initial treaty ceremony now have automated native evidence in [NOV09_IMPLEMENTATION.md](NOV09_IMPLEMENTATION.md). Human complication group acceptance, physical handout delivery, final content, rebellion, remaining treaty types/ratification, banquet and acoustics remain outstanding.

## Treaty review

With active play and Editing/Building Mode off, two participating House representatives and the separately assigned Chancellor open the lectern at0,65,2. A representative creates a public/private draft with exact multiline terms and the other representative. Each signs individually. Everyone returns to this same lectern before the Chancellor sanctifies. Closing/reopening must retain unchanged signatures; editing a draft must clear them. A party can record a breach of an active agreement. A third House should see public agreements but no private titles, terms, breaches or history. Refused draft submissions should retain the input. The create form uses a separate representative picker; it does not crowd the terms.

These are initial house agreements only. Active amendments, realm ratification and automatic war/peace effects are not part of this build. Human treaty UI/ceremony acceptance is explicitly deferred to the next review cycle, without blocking independent development. The unrelated multiplayer complication/recess/Regency review remains explicitly deferred until the owner has enough testers.

## Other Houses and the Council painting

**Other houses** shows a numbered range and total below the list. Use **Previous** and **Next**, or scroll over the House list, to move between complete pages.

**The Last Council** is a vanilla painting variant, five blocks wide and four blocks tall. With Creative operator items enabled, search for the painting by title. This command gives you the same painting.

```mcfunction
/give @s minecraft:painting[minecraft:painting/variant="last_council:the_last_council"]
```

Place it on a clear 5×4 wall. The title and artwork ship with The Last Council.
