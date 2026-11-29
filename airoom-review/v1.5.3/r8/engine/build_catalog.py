#!/usr/bin/env python3
"""Build a pure POE1 catalog from exact official exports and attributed PoB data."""
import argparse
from collections import Counter, defaultdict
import hashlib
import json
from pathlib import Path
import re
import sqlite3
import unicodedata

VERSION = "gpt-pure-3.30-2026.11.26.1"
HERE = Path(__file__).resolve().parent
REALMS = ("tw", "en")
LOCALES = {"tw": "cmn-Hant", "en": "en"}
BASE_GROUPS = {"accessory", "armour", "jewel", "flask", "weapon", "heistequipment", "tincture"}

def norm(s):
    return re.sub(r"[\s'’‘‐‑–_．·.]+", "", unicodedata.normalize("NFKC", s).casefold())

def encode(obj):
    return json.dumps(obj, ensure_ascii=False, sort_keys=True, separators=(",", ":"))

def rows(path):
    for line in path.read_text(encoding="utf-8").splitlines():
        if line and not line.startswith("#"):
            yield line.split("\t")

def docs(path):
    return json.loads(path.read_bytes())["result"]

def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

def flags(e, name):
    return bool(e.get("flags", {}).get(name))

def namespace(c, e):
    if flags(e, "unique"):
        return "unique"
    return "base" if c in BASE_GROUPS else c

def slim(row):
    return {k: v for k, v in row.items() if k not in {"image", "icon", "artFilename"}}

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("reference", type=Path)
    parser.add_argument("upstream", type=Path, help="ExileAppraiser data/poe1 from pinned v0.3.13")
    parser.add_argument("prior", type=Path, help="PR 37 GPT-only increments, never the previous full search vocabulary")
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    ref, output = args.reference, args.output
    output.mkdir(parents=True, exist_ok=True)
    lock = {"version": VERSION, "official_utc_date": "2026-11-26", "files": {}}
    for f in sorted(ref.glob("*.json")):
        lock["files"][f.name] = digest(f)
    for f in sorted((ref / "assets").glob("*.tsv")):
        lock["files"]["assets/"+f.name] = digest(f)
    for realm, locale in LOCALES.items():
        for domain in ("items", "stats"):
            f = args.upstream / locale / f"{domain}.ndjson"
            lock["files"][f"appraiser/{locale}/{domain}.ndjson"] = digest(f)
    for f in ("pob.zip", "pob-data.ndjson"):
        lock["files"][f] = digest(ref/f)
    for f in ("stat-delta.tsv", "term-delta.tsv"):
        lock["files"]["prior/"+f] = digest(args.prior/f)
    for f in ("community.tsv", "sources.tsv", "grammar.json", "mechanics.tsv"):
        lock["files"]["seed/"+f] = digest(HERE/f)

    file = output / "catalog.sqlite"
    if file.exists():
        file.unlink()
    db = sqlite3.connect(file)
    db.executescript("""
      PRAGMA user_version=2;
      CREATE TABLE items(realm TEXT, category TEXT, kind TEXT, name TEXT, name_key TEXT,
        base TEXT, base_key TEXT, discriminator TEXT, data TEXT);
      CREATE INDEX item_name ON items(realm,name_key,kind);
      CREATE INDEX item_base ON items(realm,base_key);
      CREATE TABLE paired_entities(kind TEXT, en TEXT, tw TEXT, source TEXT, PRIMARY KEY(kind,en,tw)) WITHOUT ROWID;
      CREATE TABLE stats(realm TEXT, id TEXT, category TEXT, text TEXT, data TEXT, PRIMARY KEY(realm,id)) WITHOUT ROWID;
      CREATE TABLE static(realm TEXT, type TEXT, id TEXT, text TEXT, PRIMARY KEY(realm,type,id)) WITHOUT ROWID;
      CREATE TABLE trade_filters(realm TEXT, section TEXT, id TEXT, data TEXT, PRIMARY KEY(realm,section,id)) WITHOUT ROWID;
      CREATE TABLE passive(id INTEGER PRIMARY KEY, en TEXT, tw TEXT, ascendancy TEXT, notable INTEGER, keystone INTEGER, mastery INTEGER, effects TEXT);
      CREATE TABLE affix_pool(source TEXT, id TEXT, affix_group TEXT, side TEXT, item_level INTEGER,
        ranges TEXT, verified_trade_ids TEXT, spawn_tags TEXT, spawn_weights TEXT, PRIMARY KEY(source,id)) WITHOUT ROWID;
      CREATE TABLE natural_tier(base_en TEXT, id TEXT, tier INTEGER, item_level INTEGER, min INTEGER, max INTEGER, side TEXT);
      CREATE INDEX natural_tier_key ON natural_tier(base_en,id,tier);
      CREATE TABLE related_source(domain TEXT, ordinal INTEGER, values_json TEXT, PRIMARY KEY(domain,ordinal)) WITHOUT ROWID;
      CREATE TABLE terms(kind TEXT, alias TEXT, key TEXT, target TEXT, canonical TEXT, note TEXT,
        source TEXT, locale TEXT, attested_patch TEXT, confidence TEXT, status TEXT, origin TEXT);
      CREATE INDEX term_key ON terms(key,status);
      CREATE TABLE sources(id TEXT PRIMARY KEY, url TEXT, role TEXT, version TEXT, confidence TEXT) WITHOUT ROWID;
      CREATE TABLE mechanics(type TEXT, key TEXT, version TEXT, source TEXT, facts TEXT, PRIMARY KEY(type,key)) WITHOUT ROWID;
    """)
    official_names, official_ids = {}, {}
    for realm in REALMS:
        names, ids = set(), set()
        for section in docs(ref/f"{realm}-items.json"):
            for e in section["entries"]:
                category = section["id"]
                kind = namespace(category, e)
                base = e["type"]
                name = e.get("name") or base
                db.execute("INSERT INTO items VALUES(?,?,?,?,?,?,?,?,?)",
                           (realm,category,kind,name,norm(name),base,norm(base),e.get("disc",""),encode(slim(e))))
                names.add((kind, name))
        for section in docs(ref/f"{realm}-stats.json"):
            for e in section["entries"]:
                ids.add(e["id"])
                db.execute("INSERT OR IGNORE INTO stats VALUES(?,?,?,?,?)", (realm,e["id"],section["id"],e["text"],encode(slim(e))))
        for section in docs(ref/f"{realm}-static.json"):
            for e in section["entries"]:
                db.execute("INSERT OR IGNORE INTO static VALUES(?,?,?,?)",(realm,section["id"],e["id"],e["text"]))
        for section in docs(ref/f"{realm}-filters.json"):
            for e in section["filters"]:
                db.execute("INSERT INTO trade_filters VALUES(?,?,?,?)",(realm,section["id"],e["id"],encode(e)))
        official_names[realm], official_ids[realm] = names, ids

    by_language = {}
    for realm, locale in LOCALES.items():
        data = defaultdict(set)
        with (args.upstream/locale/"items.ndjson").open() as f:
            for l in f:
                r = json.loads(l)
                ns = r["namespace"]
                kind = "unique" if ns=="UNIQUE" else "base" if ns=="ITEM" and r.get("craftable") else "item" if ns=="ITEM" else ns.lower()
                data[kind,r["refName"]].add(r["name"])
        by_language[realm] = data
    official_text = {r: {n for _,n in names} for r,names in official_names.items()}
    pair = {}
    for (kind, en), names in by_language["tw"].items():
        if (kind,en) not in by_language["en"] or len(names)!=1:
            continue
        tw = next(iter(names))
        if en not in official_text["en"] or tw not in official_text["tw"]:
            continue
        if kind in {"unique","base"} and ((kind,en) not in official_names["en"] or (kind,tw) not in official_names["tw"]):
            continue
        pair[kind,en] = tw
        db.execute("INSERT INTO paired_entities VALUES(?,?,?,?)",(kind,en,tw,"appraiser bilingual bridge; both labels verified against 2026-11-26 official endpoints"))

    both = official_ids["tw"] & official_ids["en"]
    zh_passives = {int(r[0]):r[3] for r in rows(ref/"assets/passives.tsv") if len(r)>=4 and r[3]}
    with (ref/"pob-data.ndjson").open() as src:
        for line in src:
            obj = json.loads(line)
            if obj["kind"]=="passive":
                db.execute("INSERT INTO passive VALUES(?,?,?,?,?,?,?,?)",(obj["id"],obj["en"],zh_passives.get(obj["id"]),obj["ascendancy"],
                    obj["notable"],obj["keystone"],obj["mastery"],encode(obj["effects"])))
            else:
                # Effects and tags are preserved even without a trade ID.
                ids = sorted({f"explicit.stat_{h}" for h in obj["hashes"]}&both)
                db.execute("INSERT INTO affix_pool VALUES(?,?,?,?,?,?,?,?,?)",(obj["source"],obj["id"],obj["group"],obj["side"],obj["level"],
                           encode(obj["ranges"]),encode(ids),encode(obj["tags"]),encode(obj["weights"])))
    bases = {}
    removed_tiers = 0
    for r in rows(ref/"assets/tier-ladders.tsv"):
        if r[0]=="B":
            bases[r[2]]=r[1]
            continue
        if r[0]=="T":
            if r[2] not in both:
                removed_tiers += 1
                continue
            db.execute("INSERT INTO natural_tier VALUES(?,?,?,?,?,?,?)",(bases[r[1]],r[2],*map(int,r[3:7]),r[7]))
    for typ in ("cluster-enchants","cluster-mods","cluster-notables","gem-catalog","unique-ranges","divination-drops"):
        for i,r in enumerate(rows(ref/"assets"/f"{typ}.tsv")):
            # Keep numeric/name facts, discard the final card art URL.
            if typ=="divination-drops":
                r=r[:-1]
            db.execute("INSERT INTO related_source VALUES(?,?,?)",(typ,i,encode(r)))
    sources = list(rows(HERE/"sources.tsv"))
    db.executemany("INSERT INTO sources VALUES(?,?,?,?,?)",sources)
    known_sources = {r[0] for r in sources}
    for rule in rows(HERE/"mechanics.tsv"):
        assert set(rule[3].split("|"))<=known_sources
        db.execute("INSERT INTO mechanics VALUES(?,?,?,?,?)",rule)

    attested = {(kind,norm(alias),target) for kind,alias,target,source,locale,patch,confidence in rows(HERE/"community.tsv")
                if confidence != "hold"}
    grammar = json.loads((HERE/"grammar.json").read_text())
    for spec in grammar["stats"].values():
        if spec["id"] not in both:
            raise ValueError("unverified grammar stat "+spec["id"])
        for alias in spec["aliases"]:
            attested.add(("stat",norm(alias),spec["id"]))
    legacy_count = 0
    for alias,t_id,label,_ in rows(args.prior/"stat-delta.tsv"):
        if t_id not in both:
            status="hold-id"
        else:
            status="active" if ("stat",norm(alias),t_id) in attested else "hold-usage"
        db.execute("INSERT INTO terms VALUES(?,?,?,?,?,?,?,?,?,?,?,?)",
            ("stat",alias,norm(alias),t_id,label,"","legacy-gpt|stats-live|stats-en","mixed","rechecked-3.30","id-verified; usage legacy",status,"legacy"))
        legacy_count += 1
    for kind,alias,target,canonical,note in rows(args.prior/"term-delta.tsv"):
        if kind in {"base","unique","item"}:
            actual = pair.get((kind,target),None)
            if actual != canonical:
                status="hold-target"
            else:
                status="active" if (kind,norm(alias),target) in attested else "hold-usage"
        else:
            # Context and complex aliases are research evidence, not guarantees of a factual recommendation.
            status = "reference"
        db.execute("INSERT INTO terms VALUES(?,?,?,?,?,?,?,?,?,?,?,?)",
            (kind,alias,norm(alias),target,canonical,note,"legacy-gpt","mixed","rechecked-3.30",
             "target rechecked where official target exists",status,"legacy"))
        legacy_count += 1
    assert legacy_count==957,legacy_count
    for kind,alias,target,source,locale,patch,confidence in rows(HERE/"community.tsv"):
        assert set(source.split("|"))<=known_sources
        canonical=pair.get((kind,target),"")
        status="hold-ambiguous" if confidence=="hold" else "context" if kind not in {"unique","base","item"} else "active" if canonical else "hold-target"
        db.execute("INSERT INTO terms VALUES(?,?,?,?,?,?,?,?,?,?,?,?)",
            (kind,alias,norm(alias),target,canonical,"",source,locale,patch,confidence,status,"community"))
    # A spelling that points to multiple entities never silently selects one.
    db.execute("""UPDATE terms SET status='hold-collision' WHERE status='active' AND key IN
        (SELECT key FROM terms WHERE status='active' GROUP BY key
        HAVING COUNT(DISTINCT kind||':'||target)>1)""")
    db.commit()
    db.execute("VACUUM")
    assert db.execute("PRAGMA integrity_check").fetchone()[0]=="ok"
    counts={table:db.execute(f"SELECT COUNT(*) FROM {table}").fetchone()[0] for table in
        ("items","stats","static","trade_filters","paired_entities","passive","affix_pool","natural_tier","related_source","terms","mechanics")}
    counts["official_items_by_realm_kind"] = db.execute("SELECT realm,kind,COUNT(*) FROM items GROUP BY realm,kind").fetchall()
    counts["term_status"] = db.execute("SELECT origin,kind,status,COUNT(*) FROM terms GROUP BY origin,kind,status").fetchall()
    counts["removed_tier_rows_id_absent_in_realm"] = removed_tiers
    counts["bilingual_official_trade_ids"] = len(both)
    lock["counts"]=counts
    lock["catalog_sha256"]=digest(file)
    output.joinpath("catalog.lock.json").write_text(json.dumps(lock,ensure_ascii=False,indent=2)+"\n")
    print(json.dumps(counts,ensure_ascii=False,indent=2))

if __name__=="__main__":
    main()
