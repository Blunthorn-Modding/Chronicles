# Optional needs content

Fresh-profile draft. A cap is the maximum **additional** need severity allowed by a selected secret; it does not rate the secret itself. Resource overrides and incompatibilities are explicit author choices. Existing installed profiles are not migrated by this content file.

## Resources and public offers

| Resource ID | Label | Public suppliers |
|---|---|---|
| `grain` | Grain | House Harrowmere |
| `timber` | Timber | House Brackenholt |
| `fuel` | Fuel | House Brackenholt |
| `weapons` | Weapons | House Morcant |
| `iron` | Iron | House Morcant |
| `transport` | Transport | House Rooke, House Tern |
| `salt` | Salt | House Marwick |
| `preserved_food` | Preserved food | House Marwick |
| `horses` | Horses | House Keld |
| `credit` | Credit | House Caldren |
| `wagons` | Wagons | House Avenor |
| `stone` | Stone | House Durnholt |
| `refuge` | Refuge | House Selwyn |

## Secret metadata

| Secret | Additional-need cap | Offers added | Offers removed | Incompatible need tags |
|---|---|---|---|---|
| H01-I01 | SEVERE | - | - | `need.grain` |
| H01-I02 | NONE | - | `grain` | `need.grain` |
| H01-I03 | NONE | - | `grain` | `need.grain` |
| H01-I04 | MEDIUM | - | - | - |
| H01-I05 | MEDIUM | - | - | - |
| H02-I01 | SEVERE | - | - | `need.fuel` |
| H02-I02 | SEVERE | - | - | `need.timber` |
| H02-I03 | LIGHT | - | - | - |
| H02-I04 | NONE | - | `timber` | `need.timber` |
| H02-I05 | SEVERE | - | - | - |
| H03-I01 | SEVERE | - | - | `need.weapons` |
| H03-I02 | NONE | - | - | - |
| H03-I03 | NONE | - | `weapons` | `need.weapons` |
| H03-I04 | MEDIUM | - | - | - |
| H03-I05 | SEVERE | - | - | `need.iron` |
| H04-I01 | SEVERE | - | - | `need.transport` |
| H04-I02 | NONE | - | `transport` | - |
| H04-I03 | MEDIUM | - | - | - |
| H04-I04 | NONE | - | - | - |
| H04-I05 | MEDIUM | - | - | - |
| H05-I01 | NONE | - | - | `need.transport` |
| H05-I02 | MEDIUM | - | - | - |
| H05-I03 | LIGHT | - | - | - |
| H05-I04 | MEDIUM | - | - | - |
| H05-I05 | MEDIUM | - | - | - |
| H06-I01 | SEVERE | - | - | `need.salt` |
| H06-I02 | NONE | - | `preserved_food` | `need.preserved_food` |
| H06-I03 | SEVERE | - | - | `need.preserved_food` |
| H06-I04 | NONE | - | `salt` | `need.salt` |
| H06-I05 | MEDIUM | - | - | - |
| H07-I01 | SEVERE | - | - | `need.horses` |
| H07-I02 | MEDIUM | - | - | - |
| H07-I03 | NONE | - | `horses` | `need.horses` |
| H07-I04 | LIGHT | - | - | - |
| H07-I05 | MEDIUM | - | - | - |
| H08-I01 | MEDIUM | - | - | - |
| H08-I02 | LIGHT | - | - | - |
| H08-I03 | SEVERE | `grain` | - | `need.grain` |
| H08-I04 | LIGHT | - | - | - |
| H08-I05 | MEDIUM | - | - | - |
| H09-I01 | MEDIUM | - | - | - |
| H09-I02 | MEDIUM | - | - | - |
| H09-I03 | MEDIUM | - | - | - |
| H09-I04 | LIGHT | - | - | - |
| H09-I05 | LIGHT | - | - | - |
| H10-I01 | LIGHT | - | - | - |
| H10-I02 | SEVERE | `credit` | - | - |
| H10-I03 | MEDIUM | - | - | - |
| H10-I04 | LIGHT | - | - | - |
| H10-I05 | NONE | - | - | - |
| H11-I01 | MEDIUM | - | - | - |
| H11-I02 | LIGHT | - | - | - |
| H11-I03 | MEDIUM | - | - | - |
| H11-I04 | LIGHT | - | - | - |
| H11-I05 | MEDIUM | - | - | - |
| H12-I01 | SEVERE | - | - | `need.wagons` |
| H12-I02 | NONE | - | `wagons` | `need.wagons` |
| H12-I03 | SEVERE | `transport` | - | - |
| H12-I04 | MEDIUM | - | - | - |
| H12-I05 | NONE | - | - | - |
| H13-I01 | SEVERE | - | - | `need.credit` |
| H13-I02 | SEVERE | - | - | - |
| H13-I03 | NONE | - | `credit` | `need.credit` |
| H13-I04 | NONE | - | `credit` | `need.credit` |
| H13-I05 | NONE | - | `credit` | `need.credit` |
| H14-I01 | NONE | - | - | - |
| H14-I02 | NONE | - | - | - |
| H14-I03 | SEVERE | - | - | `need.stone` |
| H14-I04 | MEDIUM | `credit` | - | - |
| H14-I05 | MEDIUM | - | - | - |
| H15-I01 | SEVERE | - | - | `need.refuge` |
| H15-I02 | NONE | - | - | - |
| H15-I03 | MEDIUM | `transport` | - | - |
| H15-I04 | NONE | - | - | `need.fuel` |
| H15-I05 | NONE | - | `refuge` | `need.refuge` |
| H16-I01 | MEDIUM | - | - | - |
| H16-I02 | SEVERE | `refuge` | - | `need.refuge` |
| H16-I03 | NONE | - | - | - |
| H16-I04 | LIGHT | - | - | - |
| H16-I05 | LIGHT | - | - | - |
| S01 | MEDIUM | - | - | - |
| S02 | MEDIUM | - | - | - |
| S03 | LIGHT | - | - | - |
| S04 | LIGHT | - | - | - |
| S05 | LIGHT | - | - | - |
| S06 | MEDIUM | - | - | - |
| S07 | MEDIUM | - | - | - |
| S08 | LIGHT | - | - | - |
| S09 | LIGHT | - | - | - |
| S10 | MEDIUM | - | - | - |
| S11 | LIGHT | - | - | - |
| S12 | LIGHT | - | - | - |
| S13 | SEVERE | `stone` | - | - |
| S14 | LIGHT | - | - | - |
| S15 | MEDIUM | - | - | - |
| S16 | LIGHT | - | - | - |
| S17 | SEVERE | `credit` | - | `need.credit` |
| S18 | LIGHT | - | - | - |
| S19 | LIGHT | - | - | - |
| S20 | NONE | - | - | - |
| S21 | LIGHT | - | - | - |
| S22 | LIGHT | - | - | - |
| S23 | MEDIUM | - | - | - |
| S24 | LIGHT | - | - | - |
| S25 | LIGHT | - | - | - |
| S26 | LIGHT | - | - | - |
| S27 | LIGHT | - | - | - |
| S28 | MEDIUM | - | - | - |
| S29 | LIGHT | - | - | - |
| S30 | MEDIUM | - | - | - |
| S31 | LIGHT | - | - | - |
| S32 | NONE | - | - | - |
| S33 | MEDIUM | - | - | - |
| S34 | LIGHT | - | - | - |
| S35 | NONE | - | - | `need.credit` |
| S36 | NONE | - | - | `need.weapons` |
| S37 | LIGHT | - | - | - |
| S38 | NONE | - | - | `need.grain` |
| S39 | MEDIUM | - | - | - |
| S40 | NONE | - | - | - |
| S41 | LIGHT | - | - | - |
| S42 | LIGHT | - | - | - |
| S43 | LIGHT | - | - | - |
| S44 | MEDIUM | - | - | - |
| S45 | LIGHT | - | - | - |
| S46 | SEVERE | `grain` | - | `need.grain` |
| S47 | LIGHT | - | - | - |
| S48 | SEVERE | - | - | - |
| S49 | LIGHT | - | - | - |
| S50 | LIGHT | - | - | - |

## Factual secret incompatibilities

These pairs cannot both be drawn for one House. The vetoes are reciprocal and concern a direct factual conflict, not a difference of opinion or a mere debt.

| House secret | General secret | Reason |
|---|---|---|
| H13-I03 | S17 | Caldren would have to sell loans to meet a large withdrawal, while the family has a hidden reserve available to fund several projects without borrowing. |

## Need pool

Each need has weight 1 and the tag `need.<resource ID>`. Its scope excludes Houses whose public offer includes that resource.

### grain_harvest

**MEDIUM | grain**

A poor harvest has left several of your towns short of grain for winter. Local stores can cover the first months, but merchants are already charging more and families fear what will happen when those stores run low.

### grain_relief

**SEVERE | grain**

People displaced by a failed harvest have arrived across your province. The grain set aside for winter will not feed both the newcomers and the established towns, and the next harvest is still many months away.

### timber_repairs

**MEDIUM | timber**

Storms damaged roofs and public buildings throughout your province. Local timber merchants cannot supply enough seasoned wood for the repairs before winter, leaving several communities exposed if the work is delayed.

### timber_works

**LIGHT | timber**

Your towns have agreed to repair their market buildings, but their usual timber supplier has ended its contract. The work will stall unless a substantial new supply becomes available at terms the towns can afford.

### fuel_winter

**SEVERE | fuel**

An early cold season has exhausted much of the fuel stored for your provincial towns. The remaining stock cannot last the winter, and prices are rising as neighbouring districts protect their own supplies.

### fuel_workshops

**MEDIUM | fuel**

A shortage of charcoal threatens to close workshops across your province. Their usual suppliers have already committed their stock elsewhere, and the closures would cost many workers their income through the winter.

### weapons_guard

**MEDIUM | weapons**

Your provincial guards need replacement weapons after years of wear. Local workshops cannot fill an order of this size before winter, and the House faces pressure from towns that rely on the guards.

### weapons_reserve

**LIGHT | weapons**

Your House promised to restore a reserve of weapons for its provincial guards. The previous supplier has withdrawn, leaving the promise unfulfilled and the towns questioning whether the House can equip them.

### transport_winter

**SEVERE | transport**

The carriers who normally move your province's winter supplies have withdrawn after a dispute over costs. Goods remain in storehouses while outlying towns have only a short supply left and roads will soon become harder to use.

### transport_trade

**MEDIUM | transport**

Merchants across your province cannot move their goods to market because their usual carriers have taken other contracts. The delay threatens a season of income for the towns that depend on the trade.

### salt_curing

**MEDIUM | salt**

Your province's food producers lack enough salt to preserve their winter stock. Their regular supplier has cancelled its deliveries, and without another source much of the meat and fish will spoil before it can be stored.

### salt_contract

**LIGHT | salt**

A group of towns in your province agreed to buy salt together, but the merchant who took their order has closed the business. The towns need a new supply before their seasonal preserving work can begin.

### food_stores

**SEVERE | preserved_food**

Spoilage has ruined most of the preserved food set aside for your province's winter. Several towns have little left in reserve, and fresh supplies alone will not keep through the cold months.

### food_refuge

**MEDIUM | preserved_food**

A sudden influx of displaced households has strained the food stores in your provincial towns. Their kitchens need provisions that will keep through winter, while the usual merchants have already sold their available stock.

### horses_carriers

**MEDIUM | horses**

Disease has reduced the horses used by your province's carriers. The remaining teams cannot maintain the usual routes through winter, leaving merchants and communities uncertain when their goods will arrive.

### horses_guards

**LIGHT | horses**

Your provincial riders need replacement horses after several animals became unfit for long journeys. Local breeders cannot supply enough this season, and the riders' regular patrols and messages are already delayed.

### credit_wages

**SEVERE | credit**

Your House must pay a large season of wages before its estate income arrives. Its usual lender has withdrawn, and without another source of credit the House faces widespread unpaid workers and interrupted services.

### credit_orders

**MEDIUM | credit**

Merchants in your province need credit to pay for their next season's orders. Their usual lender has stopped making new loans, threatening the trade income on which several towns depend.

### stone_roads

**MEDIUM | stone**

Roads serving several of your towns need major repairs before winter. Their usual quarry cannot fill the stone order, and without enough material the towns face another season of slow and dangerous travel.

### refuge_storm

**SEVERE | refuge**

Storms have made homes across your province unsafe. Local shelters are full, and many displaced households need protected places to stay through winter while repairs are arranged in their communities.
