# The Last Council 0.2.1

Requires Chronicle Core 0.3.1 or later. Built for Minecraft 1.21.10 with Fabric.

## Council play

- Ten new Council interruptions replace the original stock pool. Each brings a specific problem or offer for the Houses to act on, with a short door sound distinct from the Council-call bell.
- The Chancellor still discovers each interruption alongside the Houses. Interruptions arrive between ballots, with a recess when one reaches the regency vote or meeting close.
- Servers using the original stock pool receive the new pool on startup. Custom pools and already-drawn interruptions are preserved.

## Houses and map setup

- The default cast catalogue has 16 Houses with revised public information, private House entries, secrets and goals. The number of goals per House is configurable.
- House papers can include one private concern when the drawn secrets allow it and another House in play can supply a matching resource. Operators can edit those rules in the Source catalogue.
- **Other houses** shows a visible page range. After the papers are issued, assigned Houses are listed first and unassigned Houses are dimmed.
- Assign a starting Point from **Game setup → Source catalogue → Houses**. An operator or the appointed Chancellor can use `/chronicle council houses teleport` to send online representatives to their rooms.
- **Session → Prepare replay** clears the previous cast and political progress in the running world. The map, lecterns and House starting points carry forward to the next cast.
- Rheven and Vask are included as the default foreign realms. **The Last Council** is available as a five-block-wide, four-block-tall painting.
