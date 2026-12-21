# Villager trades

Open Chronicle's Game setup menu with operator editing enabled and select **Villager trades**.

- Select a profession and its level, from Novice to Master.
- Select an existing trade to edit its costs, result, quantities, maximum uses, villager experience and price multiplier.
- Use **Add trade** to create a trade. Item buttons open the shared Chronicle catalog picker. Search, select the item, and click Add.
- A trade can have a second cost. Use **None** to remove it. On a native trade, **Native** restores the original item and quantity. Blank numeric overrides retain native values.
- **Delete trade** removes a trade from the level's pool. **Restore deleted trade** restores a native entry, and **Reset level** restores the vanilla pool.
- **Offers per level** determines how many distinct offers the villager draws from the pool when unlocking that level. Choose at least the number of entries to offer all available trades. Conditional native trades may still be unavailable for an individual villager.
- **Save level** applies the changes to subsequent trade rolls. Save or discard before choosing another profession or level.

## Existing villagers

Villagers retain their saved offers and stock when a pool is edited. When the campaign calls for updating them, select the profession and use **Rebuild villagers**, then confirm. Their unlocked offers are regenerated once upon their next trade interaction. This resets trade stock, while villager level and accumulated experience are preserved.

Vanilla profession pools are the initial settings. Native trades may generate different enchantments, prices, maps or biome-specific variants. A preview is an example of a native factory. Its original behavior and item components are retained where fields are left unchanged.

The configuration is saved as `villager-trades.json` in the active Chronicle authoring content directory. Scenario content exports include the trade pool definitions. Rebuild requests belong to the current campaign and are omitted from reusable scenario exports.

The editor uses the installed Minecraft trade definitions, including the experimental rebalance if enabled. A saved pool is tied to its native catalog fingerprint. Keep the matching Minecraft and mod set when reopening authored pools.
