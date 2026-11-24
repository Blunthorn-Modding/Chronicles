# Optional needs: UI design proposal

**Approved authoring prototype.** [Open the standalone design](../../design/last-council-needs.html). The sample content and editable controls illustrate the authoring and player views; the page performs no draw and does not save changes.

The existing Source catalogue gains an **Optional needs** selector. Its familiar list/search and text-detail layout leads to the existing style of focused, paged editor. An author supplies player-facing text, severity, required resource and applicable Houses using named choices. Each secret editor gains a proposed **Pool kind** (House information or General secret) and **Maximum extra need**: None, Light, Medium or Severe. This is author metadata, separate from gameplay flags. The two selected secret caps combine by minimum; either None blocks an extra need. Existing content defaults to None and an Unclassified pool kind, so authors must opt in and classify it deliberately; no silent migration is implied.

House and secret editors can open a focused **Draw rules** editor for resource offers and limitations when needed. Use named resources and pickers, not typed identifiers. Resource matching must consider the actual participating cast and selected secret limitations; public House presence alone is insufficient. A House cannot supply itself. Do not force a secret redeal or disclose a buyer list to make a match.

Knowledge rules contains the **Optional needs enabled** switch, the secret pool settings and the goal count. When enabled, an eligible House receives one weighted choice from its matching needs. The Keld example supplies horses while its additional need concerns grain. The issued result is saved with the papers.

For a player, a drawn need is one private paragraph appended to House information. No new tab, status, task list, severity label, supplier identity, or buyer list is shown. A need is fictional context, not a scored task or automatic penalty. There is no new preview or reroll flow.

The prototype follows the current catalogue's category controls, row selection, detail cards and focused edit flow; at compact width the list stacks above the detail. The native screen uses a compact selected-row navigator, and its existing paging and access/lifecycle protections should carry through when this design is implemented. No new top-level page is proposed.
