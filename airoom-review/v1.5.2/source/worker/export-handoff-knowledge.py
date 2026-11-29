"""Export exact trade identities from the existing signed-off handoff.15 snapshot."""
import hashlib
import json
from pathlib import Path
import sqlite3
import sys

SHA256 = "1c10ff6439fa655edc476aa68f75b7e4be00123cc0dc0ad23520658220417eda"
catalog = Path(sys.argv[1]).resolve()
if hashlib.sha256(catalog.read_bytes()).hexdigest() != SHA256:
    raise SystemExit("Expected the approved handoff.15 SQLite catalog")

output = Path(__file__).resolve().parents[1] / "dist" / "handoff-knowledge.js"
with sqlite3.connect(f"{catalog.as_uri()}?mode=ro", uri=True) as db:
    categories = {}
    for realm, data in db.execute("SELECT realm,data FROM trade_filters WHERE section='type_filters' AND id='category'"):
        categories[realm] = {option["id"]: option["text"] for option in json.loads(data)["option"]["options"]
                             if option["id"]}
    identities = {}
    for realm in ("tw", "en"):
        rows = db.execute("""SELECT DISTINCT name,kind,base,discriminator FROM items WHERE realm=? AND kind IN ('base','unique')
                          AND name<>'' ORDER BY name,kind,base,discriminator""", (realm,))
        names = {}
        for name, kind, base, discriminator in rows:
            names.setdefault(name, []).append((kind, base, discriminator))
        identities[realm] = {name: choices[0][:2] for name, choices in names.items()
                             if len(choices) == 1 and choices[0][1] and not choices[0][2]}

    # Include only bilingual pairs with the same item kind in both official snapshots.
    pairs = []
    for en, tw in db.execute("SELECT en,tw FROM paired_entities WHERE kind IN ('base','unique') ORDER BY en,tw"):
        if identities["tw"].get(tw) and identities["en"].get(en, (None,))[0] == identities["tw"][tw][0]:
            pairs.append((en, tw))

    aliases = []
    for alias, en, tw in db.execute("""SELECT alias,target,canonical FROM terms
                                     WHERE kind='unique' AND status='active' ORDER BY alias,target"""):
        if identities["en"].get(en, (None,))[0] == identities["tw"].get(tw, (None,))[0] == "unique":
            aliases.append((alias, en, tw))

    stat_aliases = []
    for alias, target in db.execute("SELECT alias,target FROM terms WHERE kind='stat' AND status='active' ORDER BY alias,target"):
        official = dict(db.execute("SELECT realm,text FROM stats WHERE id=?", (target,)))
        if target.startswith(("explicit.stat_", "pseudo.pseudo_")) and all(realm in official and official[realm].count("#") == 1 and "\n" not in official[realm]
               for realm in ("tw", "en")):
            stat_aliases.append((alias, target, official["tw"], official["en"]))

# Direct user confirmation, scoped to the exact POE1 term. Validate identity in both snapshots.
confirmed = dict(term="箭袋弓", en="Widowhail", tw="鰥寡之托",
                 source="https://poedb.tw/tw/Widowhail")
assert (confirmed["en"], confirmed["tw"]) in pairs
assert identities["tw"][confirmed["tw"]] == ("unique", "粗製弓")
assert identities["en"][confirmed["en"]] == ("unique", "Crude Bow")
assert all(row[0] != confirmed["term"] for row in aliases)
payload = dict(confirmedAliases=[confirmed], categories=categories, identities=identities, pairs=pairs, aliases=aliases, statAliases=stat_aliases)
output.write_text("globalThis.RoomHandoffKnowledge=" + json.dumps(payload, ensure_ascii=False, separators=(",", ":")) + ";\n")
print("Exported", {realm: len(rows) for realm, rows in identities.items()}, len(pairs), len(aliases), len(stat_aliases))
