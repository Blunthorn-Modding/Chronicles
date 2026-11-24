#!/usr/bin/env python3
"""Generate the draft Last Council fresh-profile content and its review table."""
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
WORLD = ROOT / "docs/worldbuilding/last-council"
OUT = ROOT / "campaigns/last-council/src/main/resources/data/last_council/chronicle/houses.json"
DOC = WORLD / "OPTIONAL_NEEDS_CONTENT.md"
read = lambda name: (WORLD / name).read_text(encoding="utf-8")
clean = lambda s: " ".join(s.replace("`", "").split())
houses_md, secrets_md, goals_md = map(read, ("HOUSES.md", "GENERAL_SECRETS.md", "GOALS.md"))
names = re.findall(r"^## H(\d\d) \u2014 ([^\n]+)", houses_md, re.M)
assert len(names) == 16
ids = ["last_council:" + name.lower() for _, name in names]
labels = dict(re.findall(r"^\| \[H(\d\d) \u2014 [^\n]+?\]\([^\n]+?\) \| ([^\n]+?) \|$", houses_md, re.M))
houses = {}
for (num, name), hid in zip(names, ids):
    match = re.search(rf"## H{num} \u2014 [^\n]+\n\n\*\*Public\.\*\* ([\s\S]*?)(?=\n\n\*\*Private alternatives\*\*)", houses_md)
    assert match and num in labels
    houses[hid] = dict(id=hid, title="House " + name, reputation=labels[num], description=clean(match.group(1)), interests="", defaultCandidate=True)
resources = dict(grain="Grain", timber="Timber", fuel="Fuel", weapons="Weapons", iron="Iron", transport="Transport", salt="Salt", preserved_food="Preserved food", horses="Horses", credit="Credit", wagons="Wagons", stone="Stone", refuge="Refuge")
base = [["grain"], ["timber", "fuel"], ["iron", "weapons"], ["transport"], ["transport"], ["salt", "preserved_food"], ["horses"], [], [], [], [], ["wagons"], ["credit"], ["stone"], ["refuge"], []]
house_offers = dict(zip(ids, base))
# Caps describe the maximum ADDITIONAL burden, not the gravity of the secret.
house_caps = [
 ["SEVERE","NONE","NONE","MEDIUM","MEDIUM"], ["SEVERE","SEVERE","LIGHT","NONE","SEVERE"],
 ["SEVERE","NONE","NONE","MEDIUM","SEVERE"], ["SEVERE","NONE","MEDIUM","NONE","MEDIUM"],
 ["NONE","MEDIUM","LIGHT","MEDIUM","MEDIUM"], ["SEVERE","NONE","SEVERE","NONE","MEDIUM"],
 ["SEVERE","MEDIUM","NONE","LIGHT","MEDIUM"], ["MEDIUM","LIGHT","SEVERE","LIGHT","MEDIUM"],
 ["MEDIUM","MEDIUM","MEDIUM","LIGHT","LIGHT"], ["LIGHT","SEVERE","MEDIUM","LIGHT","NONE"],
 ["MEDIUM","LIGHT","MEDIUM","LIGHT","MEDIUM"], ["SEVERE","NONE","SEVERE","MEDIUM","NONE"],
 ["SEVERE","SEVERE","NONE","NONE","NONE"], ["NONE","NONE","SEVERE","MEDIUM","MEDIUM"],
 ["SEVERE","NONE","MEDIUM","NONE","NONE"], ["MEDIUM","SEVERE","NONE","LIGHT","LIGHT"]]
# Each entry is an explicit editorial override, never inferred at runtime.
removed = {"H01-I02":["grain"],"H01-I03":["grain"],"H02-I04":["timber"],"H03-I03":["weapons"],"H04-I02":["transport"],"H06-I02":["preserved_food"],"H06-I04":["salt"],"H07-I03":["horses"],"H12-I02":["wagons"],"H13-I03":["credit"],"H13-I04":["credit"],"H13-I05":["credit"],"H15-I05":["refuge"]}
extra = {"H08-I03":["grain"],"H10-I02":["credit"],"H12-I03":["transport"],"H14-I04":["credit"],"H15-I03":["transport"],"H16-I02":["refuge"],"S13":["stone"],"S17":["credit"],"S46":["grain"]}
# Block additional shortages when private text explicitly secures, or already describes a shortage of, that resource.
incompat = {"H01-I01":["grain"],"H01-I02":["grain"],"H01-I03":["grain"],"H02-I01":["fuel"],"H02-I02":["timber"],"H02-I04":["timber"],"H03-I01":["weapons"],"H03-I03":["weapons"],"H03-I05":["iron"],"H04-I01":["transport"],"H05-I01":["transport"],"H06-I01":["salt"],"H06-I02":["preserved_food"],"H06-I03":["preserved_food"],"H06-I04":["salt"],"H07-I01":["horses"],"H07-I03":["horses"],"H08-I03":["grain"],"H12-I01":["wagons"],"H12-I02":["wagons"],"H13-I01":["credit"],"H13-I03":["credit"],"H13-I04":["credit"],"H13-I05":["credit"],"H14-I03":["stone"],"H15-I01":["refuge"],"H15-I04":["fuel"],"H15-I05":["refuge"],"H16-I02":["refuge"],"S17":["credit"],"S35":["credit"],"S36":["weapons"],"S38":["grain"],"S46":["grain"]}
general_caps = ["MEDIUM","MEDIUM","LIGHT","LIGHT","LIGHT","MEDIUM","MEDIUM","LIGHT","LIGHT","MEDIUM", "LIGHT","LIGHT","SEVERE","LIGHT","MEDIUM","LIGHT","SEVERE","LIGHT","LIGHT","NONE", "LIGHT","LIGHT","MEDIUM","LIGHT","LIGHT","LIGHT","LIGHT","MEDIUM","LIGHT","MEDIUM", "LIGHT","NONE","MEDIUM","LIGHT","NONE","NONE","LIGHT","NONE","MEDIUM","NONE", "LIGHT","LIGHT","LIGHT","MEDIUM","LIGHT","SEVERE","LIGHT","SEVERE","LIGHT","LIGHT"]
ranges = {}
for entry, var, low, high in re.findall(r"^\| (H\d\d-I\d\d) \| `\$\{number\.([a-z_]+)\}` \| (\d+)\u2013(\d+) \|", houses_md, re.M):
    ranges[entry] = {var: {"min":int(low), "max":int(high)}}
private = re.findall(r"### (H\d\d-I\d\d) \u2014 [^\n]+\n\n([\s\S]*?)(?=\n(?:### H\d\d-I\d\d|## H\d\d|## Author notes))", houses_md)
general = re.findall(r"### (S\d\d) \u2014 [^\n]+\n\n([\s\S]*?)(?=\n(?:### S\d\d|## ))", secrets_md)
goal_matches = re.findall(r"### (G\d\d) \u2014 [^\n]+\n\n([\s\S]*?)(?=\n(?:### G\d\d|## ))", goals_md)
assert (len(private),len(general),len(goal_matches),len(ranges)) == (80,50,50,7)
# A depositor withdrawal requiring asset sales conflicts with the family's
# undisclosed reserve available to fund several projects without borrowing.
secret_vetoes = {"H13-I03": ["S17"], "S17": ["H13-I03"]}
def secret_id(key):
    return ("last_council:house/" + key.lower().replace("-", "_")
            if key.startswith("H") else "last_council:secret/" + key.lower())
secret_entries=[]
for key,body in private+general:
    is_house=key.startswith("H")
    hi=int(key[1:3])-1 if is_house else None
    cap=house_caps[hi][int(key[-2:])-1] if is_house else general_caps[int(key[1:])-1]
    text=clean(body)
    numbers=ranges.get(key,{})
    assert set(re.findall(r"\$\{number\.([a-z_]+)\}",text)) == set(numbers), key
    offered=extra.get(key,[]); dropped=removed.get(key,[])
    assert set(offered+dropped+incompat.get(key,[])) <= resources.keys()
    item=dict(id=secret_id(key),weight=1,text=text,facts={},numbers=numbers,applicableHouseIds=[ids[hi]] if is_house else ids,kind="HOUSE" if is_house else "GENERAL",maximumExtraNeed=cap,incompatibleNeedTags=["need."+x for x in incompat.get(key,[])],resourcesOffered=offered,resourcesRemoved=dropped)
    if key in secret_vetoes:
        item["incompatibleSecretIds"] = [secret_id(other) for other in secret_vetoes[key]]
    secret_entries.append(item)
goals=[]
for key,body in goal_matches:
    n=int(key[1:]); minimum=3 if n in (29,41) else 2 if n in (25,26,28,31,32,47) else 1
    goals.append(dict(id="last_council:goal/"+key.lower(),weight=1,text=clean(body),applicableHouseIds=ids,eligibility=dict(requiresOwnCandidate=n==1,requiresOtherCandidate=2<=n<=7,minimumHouses=minimum)))

# Each is a fictional situation, not a delivery objective or a guaranteed solution.
need_rows = [
 ("grain_harvest", "grain", "MEDIUM", "A poor harvest has left several of your towns short of grain for winter. Local stores can cover the first months, but merchants are already charging more and families fear what will happen when those stores run low."),
 ("grain_relief", "grain", "SEVERE", "People displaced by a failed harvest have arrived across your province. The grain set aside for winter will not feed both the newcomers and the established towns, and the next harvest is still many months away."),
 ("timber_repairs", "timber", "MEDIUM", "Storms damaged roofs and public buildings throughout your province. Local timber merchants cannot supply enough seasoned wood for the repairs before winter, leaving several communities exposed if the work is delayed."),
 ("timber_works", "timber", "LIGHT", "Your towns have agreed to repair their market buildings, but their usual timber supplier has ended its contract. The work will stall unless a substantial new supply becomes available at terms the towns can afford."),
 ("fuel_winter", "fuel", "SEVERE", "An early cold season has exhausted much of the fuel stored for your provincial towns. The remaining stock cannot last the winter, and prices are rising as neighbouring districts protect their own supplies."),
 ("fuel_workshops", "fuel", "MEDIUM", "A shortage of charcoal threatens to close workshops across your province. Their usual suppliers have already committed their stock elsewhere, and the closures would cost many workers their income through the winter."),
 ("weapons_guard", "weapons", "MEDIUM", "Your provincial guards need replacement weapons after years of wear. Local workshops cannot fill an order of this size before winter, and the House faces pressure from towns that rely on the guards."),
 ("weapons_reserve", "weapons", "LIGHT", "Your House promised to restore a reserve of weapons for its provincial guards. The previous supplier has withdrawn, leaving the promise unfulfilled and the towns questioning whether the House can equip them."),
 ("transport_winter", "transport", "SEVERE", "The carriers who normally move your province's winter supplies have withdrawn after a dispute over costs. Goods remain in storehouses while outlying towns have only a short supply left and roads will soon become harder to use."),
 ("transport_trade", "transport", "MEDIUM", "Merchants across your province cannot move their goods to market because their usual carriers have taken other contracts. The delay threatens a season of income for the towns that depend on the trade."),
 ("salt_curing", "salt", "MEDIUM", "Your province's food producers lack enough salt to preserve their winter stock. Their regular supplier has cancelled its deliveries, and without another source much of the meat and fish will spoil before it can be stored."),
 ("salt_contract", "salt", "LIGHT", "A group of towns in your province agreed to buy salt together, but the merchant who took their order has closed the business. The towns need a new supply before their seasonal preserving work can begin."),
 ("food_stores", "preserved_food", "SEVERE", "Spoilage has ruined most of the preserved food set aside for your province's winter. Several towns have little left in reserve, and fresh supplies alone will not keep through the cold months."),
 ("food_refuge", "preserved_food", "MEDIUM", "A sudden influx of displaced households has strained the food stores in your provincial towns. Their kitchens need provisions that will keep through winter, while the usual merchants have already sold their available stock."),
 ("horses_carriers", "horses", "MEDIUM", "Disease has reduced the horses used by your province's carriers. The remaining teams cannot maintain the usual routes through winter, leaving merchants and communities uncertain when their goods will arrive."),
 ("horses_guards", "horses", "LIGHT", "Your provincial riders need replacement horses after several animals became unfit for long journeys. Local breeders cannot supply enough this season, and the riders' regular patrols and messages are already delayed."),
 ("credit_wages", "credit", "SEVERE", "Your House must pay a large season of wages before its estate income arrives. Its usual lender has withdrawn, and without another source of credit the House faces widespread unpaid workers and interrupted services."),
 ("credit_orders", "credit", "MEDIUM", "Merchants in your province need credit to pay for their next season's orders. Their usual lender has stopped making new loans, threatening the trade income on which several towns depend."),
 ("stone_roads", "stone", "MEDIUM", "Roads serving several of your towns need major repairs before winter. Their usual quarry cannot fill the stone order, and without enough material the towns face another season of slow and dangerous travel."),
 ("refuge_storm", "refuge", "SEVERE", "Storms have made homes across your province unsafe. Local shelters are full, and many displaced households need protected places to stay through winter while repairs are arranged in their communities.")]
needs=[]
for name,resource,severity,text in need_rows:
    # A public supplier is excluded from its own natural shortage.
    applicable=[hid for hid in ids if resource not in house_offers[hid]]
    assert 30 <= len(text.split()) <= 45, (name,len(text.split()))
    needs.append(dict(id="last_council:need/"+name,weight=1,text=text,severity=severity,resourceId=resource,applicableHouseIds=applicable,incompatibilityTags=["need."+resource]))
output=dict(schema=3,note="Draft Last Council worldbuilding for fresh profiles.",houses=houses,secrets=secret_entries,goals=goals,secretsPerHouse=2,goalsPerHouse=2,knowledgeChancePercent=30,secretDrawMode="HOUSE_AND_GENERAL",optionalNeeds=dict(enabled=True,chancePercent=50),resources=resources,houseOffers=house_offers,needs=needs)
assert len(set(x["id"] for x in secret_entries)) == 130 and len(set(x["id"] for x in needs)) == len(needs)
OUT.write_text(json.dumps(output,ensure_ascii=False,indent=2)+"\n",encoding="utf-8")
lines=["# Optional needs content", "", "Fresh-profile draft. A cap is the maximum **additional** need severity allowed by a selected secret; it does not rate the secret itself. Resource overrides and incompatibilities are explicit author choices. Existing installed profiles are not migrated by this content file.", "", "## Resources and public offers", "", "| Resource ID | Label | Public suppliers |", "|---|---|---|"]
for resource,label in resources.items():
    suppliers=", ".join(houses[h]["title"] for h in ids if resource in house_offers[h]) or "None"
    lines.append(f"| `{resource}` | {label} | {suppliers} |")
lines += ["", "## Secret metadata", "", "| Secret | Additional-need cap | Offers added | Offers removed | Incompatible need tags |", "|---|---|---|---|---|"]
for item in secret_entries:
    short=item["id"].split("/")[-1].upper().replace("_","-")
    fmt=lambda xs: ", ".join(f"`{x}`" for x in xs) or "-"
    lines.append(f"| {short} | {item['maximumExtraNeed']} | {fmt(item['resourcesOffered'])} | {fmt(item['resourcesRemoved'])} | {fmt(item['incompatibleNeedTags'])} |")
lines += ["", "## Factual secret incompatibilities", "", "These pairs cannot both be drawn for one House. The vetoes are reciprocal and concern a direct factual conflict, not a difference of opinion or a mere debt.", "", "| House secret | General secret | Reason |", "|---|---|---|", "| H13-I03 | S17 | Caldren would have to sell loans to meet a large withdrawal, while the family has a hidden reserve available to fund several projects without borrowing. |"]
lines += ["", "## Need pool", "", "Each need has weight 1 and the tag `need.<resource ID>`. Its scope excludes Houses whose public offer includes that resource.", ""]
for item in needs:
    lines += [f"### {item['id'].split('/')[-1]}", "", f"**{item['severity']} | {item['resourceId']}**", "", item["text"], ""]
DOC.write_text("\n".join(lines),encoding="utf-8")
print(f"Generated {len(houses)} houses, {len(private)} house secrets, {len(general)} general secrets, {len(goals)} goals, {len(needs)} needs; {len(ranges)} number bindings.")
