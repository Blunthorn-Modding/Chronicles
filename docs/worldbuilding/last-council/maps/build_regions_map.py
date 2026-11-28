"""Build the editable regional atlas; stdlib only. Run with --check to validate."""

from collections import Counter, defaultdict
from html import escape
from pathlib import Path
import argparse
import math
import xml.etree.ElementTree as ET

HERE = Path(__file__).resolve().parent
OUT = HERE / "last-council-regions.svg"
V = dict(
    A=(270, 205), B=(520, 180), C=(800, 210), D=(1040, 195), E=(1250, 245),
    F=(220, 440), G=(460, 405), H=(710, 410), I=(1010, 430), J=(1290, 465),
    K=(180, 680), L=(400, 660), M=(550, 610), N=(690, 620), O=(850, 605),
    P=(1030, 660), Q=(1280, 680), R=(205, 895), S=(440, 855), T=(620, 825),
    U=(835, 850), W=(1250, 915), X=(255, 1120), Y=(490, 1170), Z=(790, 1150),
    AA=(1015, 1190), AB=(1215, 1125), SE=(1040, 885),
    CA=(850, 460), CB=(900, 555), CT=(650, 730), RV=(780, 720), RB=(815, 790),
    WT=(655, 970), WB=(550, 1060), WS=(450, 990),
)
# Shared vertex names give neighbouring regions identical boundaries.
# id, House, region, outline, colour, label position, economic/public identity
REGIONS = [
    (1, "Harrowmere", "The Breadlands", "F G M L K", "#e4d89e", (355, 510), "Grain plains and farming towns"),
    (2, "Brackenholt", "The Westwood", "A B G F", "#a9bda2", (355, 255), "Forests, timber and fuel"),
    (3, "Morcant", "The Iron Hills", "C D I H", "#b9b5ae", (890, 250), "Mines, furnaces and arms"),
    (4, "Rooke", "The Estuary Coast", "K L S R", "#b5c9bd", (290, 700), "Ports and merchant shipping"),
    (5, "Tern", "The River March", "G H N M", "#b8cbb0", (540, 555), "Bridges, ferries and toll towns"),
    (6, "Marwick", "The Salt Coast", "R S WS WB WT Z Y X", "#d4c9a7", (345, 1090), "Salt pans, fisheries and harbours"),
    (7, "Keld", "The High Pastures", "B C H G", "#cad3a6", (625, 250), "Horse breeding and upland grazing"),
    (8, "Talvern", "The Eastern March", "D E J Q P I", "#d1b8a6", (1160, 345), "Border forts, crossings and fairs"),
    (9, "Ormont", "The Union Uplands", "SE W AB AA", "#c4bed0", (1135, 965), "Former independent province"),
    (10, "Bellayne", "Court Estates", "M N CT T", "#e1c8b8", (595, 635), "Home estate; court house in capital"),
    (11, "Veyne", "Archive Vale", "O U RB RV", "#d1c6d7", (925, 815), "Archive and surrounding estates"),
    (12, "Avenor", "The Three Towns", "L M T S", "#d5c3a2", (470, 680), "Guild towns, carts and cloth"),
    (13, "Caldren", "Ledger Vale", "H CA CB O N", "#ded4b6", (780, 575), "Home estates of the banking family"),
    (14, "Durnholt", "The Stone Hills", "T RB U SE AA Z WT", "#c8b39d", (880, 1080), "Quarry towns and road stone"),
    (15, "Selwyn", "The Inner Ward", "H I P Q W SE U O CB CA", "#c0c9bd", (1100, 820), "Inland strongholds and Crown garrisons"),
    (16, "Wrenford", "The Shelter Estates", "S T WT WB WS", "#cbbda8", (545, 1000), "Home base of the street network"),
    (0, "Crown", "Royal District", "N O RV RB T CT", "#f2e5c0", (725, 665), "Neutral capital and Council palace"),
]
NODES = {
    "H01": (350, 570), "H02": (330, 325), "H03": (875, 305),
    "H04": (265, 775), "H05": (620, 480), "H06": (305, 1025),
    "H07": (600, 310), "H08": (1160, 535), "H09": (1120, 1030),
    "H10": (590, 680), "H11": (825, 740), "H12": (450, 740),
    "H13": (785, 535), "H14": (910, 995), "H15": (1070, 740),
    "H16": (540, 925), "capital": (725, 700), "north-junction": (575, 420),
    "palace-bridge": (620, 735), "west-junction": (550, 760),
    "guild-ferry": (485, 800 + 15 * 15 / 70), "mill-town": (500, 705),
    "estuary-ferry": (270, 800 - 10 * 10 / 90),
    "cart-town": (485, 835), "east-fort": (950, 565), "south-fort": (960, 760),
    "quarry-junction": (840, 900), "Vask": (1310, 560),
}
ROADS = [
    ("North Road", ["H02", (425, 355), "north-junction", "H05"]),
    ("Pasture Road", ["H07", "north-junction"]),
    ("Iron Road", ["H03", (820, 345), (750, 385), (680, 420), "H05"]),
    ("Grain Road", ["H01", (425, 500), "north-junction"]),
    ("Eastern Road", ["H05", (680, 500), "H13", "east-fort", (1040, 520), "H08", "Vask"]),
    ("Capital Road", ["H13", (740, 610), "capital"]),
    ("Estuary Road", ["H04", (350, 745), "H12", "west-junction", "palace-bridge", "capital"]),
    ("Court Lane", ["H10", "west-junction"]),
    ("Guild Road", ["H12", (480, 780), "guild-ferry", "cart-town", (525, 880), "H16"]),
    ("Mill Road", ["H12", "mill-town"]),
    ("Salt Road", ["H04", "estuary-ferry", (270, 900), "H06", (400, 1010), "H16"]),
    ("Stronghold Road", ["capital", "H11", "south-fort", "H15", (1125, 655), "H08"]),
    ("Ward Road", ["east-fort", "south-fort"]),
    ("Quarry Road", ["H11", "quarry-junction", "H14", (1030, 1020), "H09"]),
    ("Southern Road", ["H16", "WT", (755, 1000), "H14"]),
]
RIVER = [(1080, 280), (1000, 325), (920, 350), (800, 410), (720, 450),
         (620, 480), (595, 535), (610, 590), (640, 640), (655, 680),
         (620, 735), (570, 775), (500, 800), (430, 815), (360, 820),
         (280, 800), (190, 790)]
OUTLINE = "A B C D E J Q W AB AA Z Y X R K F".split()


def point(value):
    return NODES[value] if value in NODES else V[value] if isinstance(value, str) else value


def area(poly):
    return abs(sum(a[0] * b[1] - b[0] * a[1] for a, b in zip(poly, poly[1:] + poly[:1]))) / 2


def inside(p, poly):
    x, y = p
    result = False
    for a, b in zip(poly, poly[1:] + poly[:1]):
        if (a[1] > y) != (b[1] > y) and x < (b[0] - a[0]) * (y - a[1]) / (b[1] - a[1]) + a[0]:
            result = not result
    return result


def intersect(a, b, c, d):
    ax, ay = b[0] - a[0], b[1] - a[1]
    bx, by = d[0] - c[0], d[1] - c[1]
    det = ax * by - ay * bx
    if abs(det) < 1e-9:
        return None
    dx, dy = c[0] - a[0], c[1] - a[1]
    t, u = (dx * by - dy * bx) / det, (dx * ay - dy * ax) / det
    return (a[0] + t * ax, a[1] + t * ay) if -1e-8 <= t <= 1 + 1e-8 and -1e-8 <= u <= 1 + 1e-8 else None


def validate():
    edges = Counter()
    for ident, name, _, outline, *_ in REGIONS:
        vs = outline.split()
        poly = [V[v] for v in vs]
        assert inside(NODES[f"H{ident:02}" if ident else "capital"], poly), f"Seat outside {name}"
        for a, b in zip(vs, vs[1:] + vs[:1]):
            edges[tuple(sorted((a, b)))] += 1
    exterior = {tuple(sorted((a, b))) for a, b in zip(OUTLINE, OUTLINE[1:] + OUTLINE[:1])}
    assert {e for e, n in edges.items() if n == 1} == exterior, "Gap in region boundaries"
    assert set(edges.values()) == {1, 2}, "Overlapping boundaries"
    assert sum(area([V[v] for v in r[3].split()]) for r in REGIONS) == area([V[v] for v in OUTLINE]), "Region area mismatch"
    allowed = [NODES[n] for n in ("H05", "palace-bridge", "guild-ferry", "estuary-ferry")]
    graph = defaultdict(set)
    for name, route in ROADS:
        pts = [point(v) for v in route]
        for a, b in zip(pts, pts[1:]):
            graph[a].add(b)
            graph[b].add(a)
            for c, d in zip(RIVER, RIVER[1:]):
                hit = intersect(a, b, c, d)
                assert hit is None or any(math.dist(hit, p) < .01 for p in allowed), f"Unmarked river crossing: {name} at {hit}"
    seen, pending = set(), [NODES["capital"]]
    while pending:
        p = pending.pop()
        if p not in seen:
            seen.add(p)
            pending.extend(graph[p] - seen)
    assert all(NODES[f"H{i:02}"] in seen for i in range(1, 17)), "Unconnected House seat"
    print("PASS: 16 seats inside their regions; 17 regions tile the realm; all seats connected; river crossings marked.")


def build():
    svg = ['<svg xmlns="http://www.w3.org/2000/svg" width="1960" height="1450" viewBox="0 0 1960 1450" role="img" aria-labelledby="title desc">',
           '<title id="title">The Last Council — proposed regional atlas</title>',
           '<desc id="desc">Sixteen House territories and a neutral Crown district, connected roads, four marked river crossings, settlements, terrain, Rheven by sea and Vask to the east. Editable fictional proposal, not a measured scale map.</desc>',
           '<defs><pattern id="water" width="38" height="38" patternUnits="userSpaceOnUse"><path d="M2 20q8 -4 16 0t16 0" stroke="#86a6ab" stroke-width=".6" fill="none" opacity=".25"/></pattern>',
           '<pattern id="paper" width="9" height="9" patternUnits="userSpaceOnUse"><circle cx="2" cy="3" r=".6" fill="#766d55" opacity=".08"/></pattern>',
           '<g id="tree" fill="#67836a" stroke="#4d6852" stroke-width="1"><path d="M0 -12l-7 12h4l-6 8h18l-6 -8h4z"/><path d="M0 8v5"/></g>',
           '<g id="hill" fill="#aaa899" fill-opacity=".45" stroke="#7c7a6f" stroke-width="1.2"><path d="M-15 8L0 -17 15 8M-4 -9L0 -5 4 -9"/></g>',
           '<g id="fort" fill="#f9f3e5" stroke="#4c5149" stroke-width="2"><path d="M-8 7v-17h4v5h8v-5h4V7z"/></g>',
           '<g id="town" fill="#fbf6e9" stroke="#4d473d" stroke-width="2"><rect x="-5" y="-5" width="10" height="10"/></g>',
           '<style>text{font-family:Georgia,serif;fill:#343b35}.small{font-family:Arial,sans-serif}.halo{paint-order:stroke;stroke:#f5f0df;stroke-width:5;stroke-linejoin:round}.region{font-size:23px;font-weight:bold}.sub{font-size:15px;font-style:italic}.seat{font-size:14px;font-family:Arial,sans-serif}.side{font-family:Arial,sans-serif;font-size:16px}</style></defs>',
           '<rect width="1960" height="1450" fill="#f4efe2"/>',
           '<rect x="35" y="160" width="1320" height="1080" rx="8" fill="#b7cfd0"/>',
           '<rect x="35" y="160" width="1320" height="1080" rx="8" fill="url(#water)"/>']

    def add(s):
        svg.append(s)

    def line(points, **attrs):
        props = " ".join(f'{k.replace("_", "-")}="{v}"' for k, v in attrs.items())
        add(f'<polyline points="{" ".join(f"{x:.3f},{y:.3f}" for x, y in points)}" {props}/>')

    def text(x, y, content, size=16, css="", anchor="start", fill=None):
        color = f' style="fill:{fill}"' if fill else ""
        add(f'<text x="{x}" y="{y}" font-size="{size}" class="{css}" text-anchor="{anchor}"{color}>{escape(content)}</text>')

    def use(symbol, x, y, scale=1):
        add(f'<use href="#{symbol}" transform="translate({x} {y}) scale({scale})"/>')

    text(42, 62, "THE LAST COUNCIL", 40)
    text(44, 99, "REGIONAL ATLAS  /  TERRITORIES, SETTLEMENTS & ROADS", 17, "small", fill="#667267")
    text(44, 129, "Proposed geography • 23 November 2026 • Regional names and settlements are new draft additions", 15, "small", fill="#6c7167")
    text(1908, 66, "WORKING MAP 02", 16, "small", "end", "#82705a")
    text(1908, 95, "Relative geography; no fixed distance scale", 14, "small", "end", "#82705a")

    # Foreign land is separate from the coloured domestic territories.
    line([(1250, 245), (1290, 465), (1280, 680), (1355, 730), (1355, 160), (1230, 160), (1250, 245)], fill="#dcd6c7", stroke="none")
    for ident, name, region, outline, color, label, role in REGIONS:
        points = [V[v] for v in outline.split()]
        add(f'<g id="region-{ident:02}" data-house="{escape(name)}"><title>{escape(name + " — " + region + ": " + role)}</title>')
        line(points + points[:1], fill=color, stroke="#7b7d67", stroke_width="1.8", stroke_linejoin="round")
        add('</g>')
    line([V[v] for v in OUTLINE] + [V[OUTLINE[0]]], fill="url(#paper)", stroke="#596f64", stroke_width="3")
    line([V[v] for v in "D E J Q".split()], fill="none", stroke="#865e4c", stroke_width="3.5", stroke_dasharray="8 5")

    # Topography stays behind roads and labels.
    for x, y in [(270, 290), (290, 375), (370, 365), (410, 315), (285, 410), (395, 390)]:
        for dx, dy in [(0, 0), (19, 14), (-18, 21)]:
            use("tree", x + dx, y + dy, .85)
    for x, y in [(755, 250), (780, 290), (820, 280), (920, 310), (965, 270), (1000, 325), (930, 930), (975, 960), (860, 1005), (980, 1110), (1080, 1100), (1180, 1000), (1185, 1080)]:
        use("hill", x, y)
    for x, y in [(310, 975), (340, 990), (320, 950)]:
        add(f'<rect x="{x}" y="{y}" width="19" height="10" fill="#ece5ce" stroke="#9b947c"/>')
    for x, y in [(285, 545), (310, 590), (385, 610)]:
        add(f'<path d="M{x} {y}l27 5 -5 20 -27 -5zM{x+8} {y+2}l-4 19m14 -17 -4 19" fill="none" stroke="#b3a05b" stroke-width="1.4"/>')

    line(RIVER, fill="none", stroke="#f2efde", stroke_width="15", stroke_linejoin="round")
    line(RIVER, fill="none", stroke="#508b9f", stroke_width="9", stroke_linejoin="round", stroke_linecap="round")
    # River broadens into the navigable estuary, rather than ending inland.
    add('<path d="M360 815L280 789 187 775 183 807 280 811 360 825Z" fill="#508b9f"/>')
    text(960, 385, "River Aster", 17, "halo", fill="#3b7082")
    text(360, 880, "Aster estuary", 15, "halo", "middle", "#3b7082")
    for name, route in ROADS:
        pts = [point(v) for v in route]
        add(f'<g><title>{escape(name)}</title>')
        line(pts, fill="none", stroke="#f4ead7", stroke_width="7", stroke_linejoin="round", stroke_linecap="round")
        line(pts, fill="none", stroke="#88684a", stroke_width="2.8", stroke_linejoin="round", stroke_linecap="round")
        add('</g>')

    # Bridge decks span the drawn water; the ferry is visibly distinct.
    for node, angle, number in [("H05", 35, "1"), ("palace-bridge", -20, "2")]:
        x, y = NODES[node]
        add(f'<g transform="translate({x} {y}) rotate({angle})"><rect x="-18" y="-7" width="36" height="14" fill="#ede0c3" stroke="#5d4c39" stroke-width="2"/><path d="M-18 -5H18M-18 5H18" stroke="#5d4c39"/></g>')
        add(f'<circle cx="{x+21}" cy="{y-16}" r="11" fill="#f9f1df" stroke="#5d4c39"/>')
        text(x + 21, y - 12, number, 12, "small", "middle")
    for node, number in [("guild-ferry", "3"), ("estuary-ferry", "4")]:
        x, y = NODES[node]
        add(f'<circle cx="{x}" cy="{y}" r="10" fill="#dbe9e7" stroke="#3b7082" stroke-width="2"/><path d="M{x-6} {y}h12l-3 4h-6z" fill="#3b7082"/>')
        text(x + 17, y + 7, number, 13, "halo small")

    for ident in range(1, 17):
        x, y = NODES[f"H{ident:02}"]
        if ident == 5:  # Tern's town is on the north approach to its bridge.
            use("town", x - 21, y - 18)
        elif ident in (8, 15):
            use("fort", x, y)
        else:
            use("town", x, y)
    for node in ("east-fort", "south-fort"):
        use("fort", *NODES[node], .9)
    for node in ("mill-town", "cart-town"):
        use("town", *NODES[node], .8)
    x, y = NODES["capital"]
    add(f'<path d="M{x} {y-15}l4 10 12 1 -9 7 3 11 -10 -6 -10 6 3 -11 -9 -7 12 -1z" fill="#a35a42" stroke="#694537" stroke-width="1.5"/>')
    text(735, 730, "Royal capital", 17, "halo small")
    text(735, 751, "Council palace", 14, "halo small")
    text(760, 777, "Bellayne court house", 12, "halo small", "middle")

    for ident, name, region, outline, color, (x, y), role in REGIONS:
        if ident == 0:
            text(x, y, "CROWN DISTRICT", 16, "halo small", "middle")
        elif ident in (10, 11):
            text(x, y, f"H{ident:02} {name}", 17, "halo region", "middle")
            text(x, y + 20, region, 13, "halo sub", "middle")
            if ident == 11:
                line([(870, 802), (845, 785), NODES["H11"]], fill="none", stroke="#746e64", stroke_width="1")
        else:
            text(x, y, f"H{ident:02} {name}", 23, "halo region", "middle")
            text(x, y + 23, region, 15, "halo sub", "middle")

    text(425, 420, "North Road", 13, "halo small", "middle")
    text(1010, 506, "Eastern Road", 13, "halo small", "middle")
    text(127, 600, "WESTERN", 20, "", "middle", "#476e77")
    text(127, 626, "SEA", 20, "", "middle", "#476e77")
    text(126, 678, "Rheven", 22, "", "middle", "#476e77")
    text(126, 702, "across the sea", 13, "small", "middle", "#476e77")
    line([(240, 780), (180, 750), (80, 740)], fill="none", stroke="#476e77", stroke_width="1.5", stroke_dasharray="6 6")
    text(126, 730, "Shipping route", 12, "small", "middle", "#476e77")
    text(1315, 370, "VASK", 21, "", "middle", "#785a49")
    text(1315, 393, "land border", 12, "small", "middle", "#785a49")
    text(1205, 593, "Fairgate crossing", 13, "halo small", "middle")
    # Compass, deliberately without a misleading physical scale.
    add('<path d="M100 230v-38m-8 15 8 -15 8 15M85 230h30" fill="none" stroke="#4d6b65" stroke-width="2"/>')
    text(100, 184, "N", 17, "small", "middle", "#4d6b65")

    add('<rect x="1380" y="160" width="540" height="1080" rx="8" fill="#ebe6d9"/>')
    text(1405, 196, "THE SIXTEEN HOUSES", 23)
    text(1405, 223, "Colour marks home territory; symbols mark seats.", 15, "small")
    for index, row in enumerate(sorted(REGIONS[:-1])):
        ident, name, region, outline, color, label, role = row
        y = 260 + index * 43
        add(f'<rect x="1406" y="{y-15}" width="13" height="13" rx="2" fill="{color}" stroke="#868572"/>')
        text(1430, y, f"H{ident:02}  {name}", 17, "small")
        text(1430, y + 18, role, 14, "small", fill="#676c60")
    text(1405, 976, "CROSSINGS & CONNECTIONS", 19)
    for index, value in enumerate([
        "1  Tern Bridge — northern roads meet here",
        "2  Palace Bridge — capital's western approach",
        "3  Guild Ferry — Avenor to the southern road",
        "4  Estuary Ferry — Rooke to the salt coast",
        "Fairgate — Talvern's main crossing into Vask",
        "Rooke — estuary port and sea route to Rheven",
    ]):
        text(1405, 1009 + index * 29, value, 15, "small")
    text(1405, 1176, "Small estates can carry influence across the realm.", 15, "small")
    text(1405, 1201, "Wrenford's network and Selwyn's service extend", 15, "small")
    text(1405, 1222, "beyond the areas coloured for their home bases.", 15, "small")

    # Legend and drafting notes remain outside the geographic drawing.
    text(44, 1290, "READING THE MAP", 19)
    line([(46, 1320), (98, 1320)], fill="none", stroke="#88684a", stroke_width="3")
    text(110, 1326, "Principal road", 16, "small")
    line([(285, 1320), (337, 1320)], fill="none", stroke="#508b9f", stroke_width="8")
    text(350, 1326, "River / downstream to the west", 16, "small")
    use("town", 682, 1320)
    text(700, 1326, "House seat or town", 16, "small")
    use("fort", 936, 1320)
    text(955, 1326, "Fort / garrison", 16, "small")
    line([(1140, 1320), (1190, 1320)], fill="none", stroke="#865e4c", stroke_width="3", stroke_dasharray="8 5")
    text(1204, 1326, "International border", 16, "small")
    text(44, 1380, "All sixteen Houses have an identified home region and a connected route to the capital. The Crown district remains neutral.", 17, "small")
    text(44, 1411, "Draft estate boundaries show proposed landholdings, not exclusive control of trade, people or roads. Political status does not depend on territory size.", 15, "small", fill="#737365")
    add('</svg>')
    result = "\n".join(svg) + "\n"
    ET.fromstring(result)
    OUT.write_text(result, encoding="utf-8")
    print(OUT)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="Validate geography without overwriting the SVG")
    args = parser.parse_args()
    validate()
    if not args.check:
        build()
