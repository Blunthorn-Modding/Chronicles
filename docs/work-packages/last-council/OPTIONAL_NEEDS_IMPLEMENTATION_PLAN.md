# Automatic optional needs

**24 November 2026.** The automatic draw, source editor and revised default
content are implemented for the dev.22 multiplayer review. The sections
below record the design and integration steps.

[Authoring prototype](../../design/last-council-needs.html) · [UI design](OPTIONAL_NEEDS_UI_DESIGN.md)

## Result for players

The normal draw selects the House's private information, general secret and
configured goals. It can then add one short private concern to House
information. Nobody needs to deal it manually. There is no new player menu,
resource ledger, progress bar or automatic penalty.

## Rules confirmed by the owner

- Both selected secrets carry an allowance for extra needs. Represent it as
  **Maximum extra need: None / Light / Medium / Severe**.
- Take the stricter allowance: Medium plus Severe permits at most Medium.
  Either None blocks an extra need. This field describes the *additional*
  pressure allowed, not the severity of the secret already drawn.
- Match the need against resources available from the actual participating
  cast. Another House's public business alone is not proof of a usable offer.
- Keep alternative responses open, including financing, route agreements,
  imports and Council decisions when the setting supports them.
- Some Houses can receive no additional need. Do not change secrets or
  goals to guarantee a supplier, buyer or predetermined relationship.

These allowances are source metadata. They do not create Chronicle gameplay
Flags or Events, and no ongoing simulation is required.

## Repository findings at the start of the work

`CouncilContent` currently has one mixed secret pool, with `secretsPerHouse`.
It cannot yet guarantee one House-specific entry and one general secret.
The reviewed workbook's 16 Houses and new pools have not been imported into
runtime defaults.

`goalsPerHouse` already exists in the content JSON and the Knowledge rules
editor, currently bounded to 0–4. Reuse that control. The new content proposal
uses two as its default; the released sample still uses one. Do not claim
the new defaults are installed before the content migration.

The existing generator, persisted cast, source editor and import/export all
need to understand the new definitions together. A standalone selector is a
safe first slice, but is not a working live-draw integration by itself.

## Slice 1: independent selection foundation

Add `content/OptionalNeeds.java` and focused unit tests, with no changes to
the existing codecs, generator, network, defaults or persisted casts.

Inputs are the receiving House, rules from its selected secrets, effective
offers from participating Houses, the need pool, compatibility exclusions,
settings and an independent seed. Effective offers are calculated by the
caller after applying selected private information; the selector must not
guess from names or player text.

Eligible needs must:

- Fit the receiving House and the combined severity ceiling.
- Require a resource offered by at least one *other* participating House.
- Avoid explicitly incompatible tags from the selected material.

Return one need or no need. Canonical ordering and an independent random
stream keep results reproducible without changing the secrets, goals or
knowledge draw. Repeated resource needs are allowed; this is not allocation
of exclusive physical stock.

When optional needs are enabled, one need is drawn whenever at least one
candidate qualifies. Candidate weights determine which need is drawn.
Older source files may still contain a chance field. The importer accepts
it and exports the current rules.

Run:

```powershell
.\gradlew.bat --offline --no-daemon --no-parallel :campaigns:last-council:test --tests '*OptionalNeedsTest'
```

Test minimum severity, None/empty allowances, actual providers, self-supply
exclusion, applicability, compatibility, disabled/eligible issuance, no
candidates, malformed definitions, immutable inputs and deterministic
selection under reordered inputs.

## Slice 2: source authoring and portable definitions

Review the small editor additions before changing native screens, following
the owner's standing UI-first instruction. Reuse the source catalogue and
focused popups. Players see only the resulting private paragraph.

After that review, introduce a versioned source schema with:

- Explicit House-information and general-secret kinds, with one draw from
  each for the new profile. Legacy unclassified content retains its existing
  semantics until deliberately converted.
- An extra-need ceiling on each secret, defaulting to None for old content.
- Named resource offers and selected-secret additions or exclusions.
- Need text, severity, applicable Houses, resource and compatibility data.
- An enable switch, using the existing goal-count control.

All source editing paths must preserve the new fields, including editing
an unrelated title. Export/import must retain definitions without exporting
cast secrets, selected needs, seed or live progress. Strict decoding must
reject malformed or conflicting definitions before replacing the source.

## Slice 3: committed draw and privacy

Draw the existing material first, using explicit pool quotas. Determine
effective offers from that result, then select the optional need with a
separate deterministic stream. Do not reroll the committed material to make
a need fit.

Persist the selected need's resolved text and source identity with the
House's papers in a new cast schema. Old casts read as having no extra need;
never backfill or redraw them. Recovery, restart and a new Chronicle play
window must not change the result.

Late enrollment must preserve all existing papers. Its new House can use
compatible offers from the committed cast, but must not create new needs
for existing Houses. Retain the effective-offer facts needed for that check
privately; the global used-secret set does not identify each owner's source
entries today.

Use the existing recipient-specific projection and physical-copy workflow.
Do not publish supplier lists, other Houses' needs, metadata ceilings or
knowledge exposure to the receiving player. A no-need result adds no paragraph.

## Slice 4: content conversion and integrated verification

Classify the reviewed 80 House entries and 50 general secrets, author their
ceilings, resource effects and compatibility tags, and write the bounded
needs pool. House suitability and actual secret limitations must agree.
Do not assign a food shortage to a House whose drawn text already secures
that food, or pile another severe pressure onto an already overloaded draw.

Convert the accepted public Houses, goals and other approved content into
the new reusable profile. This step needs the revised Selwyn/Wrenford content
review; a selector test does not approve the writing or install the profile.

Then verify source/editor/export round trips, old-schema loading, impossible
quotas, fixed-seed casts, changing supplier variants, missing/self-only
suppliers, no-need outcomes, restart, late enrollment and recipient privacy.
Run the Last Council suite and client compilation, then a disposable native
draw/restart test. A release pack and multiplayer acceptance follow only
after the feature is actually connected.

## Ownership

Last Council owns House resources, secret classifications, need severity,
selection rules and the content. Existing Core text rendering, weighted
draw and recipient delivery can be reused. No Chronicle gameplay Flag,
generic economy or Quiet Below change is required by this design.
