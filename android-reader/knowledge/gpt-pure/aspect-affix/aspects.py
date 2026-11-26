#!/usr/bin/env python3
"""Import and query version-locked beastcraft Aspect effect links."""
import argparse
import importlib.util
from hashlib import sha256
import json
from pathlib import Path
import re
import shutil
import sqlite3
import unicodedata

HERE = Path(__file__).resolve().parent
VERSION = "gpt-pure-3.30-2026.11.26.6-handoff.2"
R6_SHA = "a6b1630ec32156eabc4202600b77e76cb40d4bfcced60649320f1648698e80bf"
REFERENCES = ["https://poedb.tw/tw/Bestiary_Recipe", "https://poedb.tw/tw/Aspect",
              "https://poedb.tw/tw/Modifiers_list"]
ASPECTS = (
    ("Bird", "Aspect of the Avian", "飛羽祝福"),
    ("Cat", "Aspect of the Cat", "傲貓祝福"),
    ("Crab", "Aspect of the Crab", "蟹將祝福"),
    ("Spider", "Aspect of the Spider", "毒蛛祝福"),
)


def digest(path):
    return sha256(path.read_bytes()).hexdigest()


def connect(path):
    db = sqlite3.connect(path.resolve().as_uri() + "?mode=ro", uri=True)
    db.row_factory = sqlite3.Row
    return db


def populate(db):
    db.executescript("""
        CREATE TABLE affix_effect_link(
            stat_id TEXT NOT NULL, source TEXT NOT NULL, mod_id TEXT NOT NULL,
            method TEXT NOT NULL, family TEXT NOT NULL, side TEXT NOT NULL, skill_level INTEGER NOT NULL,
            PRIMARY KEY(stat_id,source,mod_id)
        ) WITHOUT ROWID;
        CREATE UNIQUE INDEX affix_effect_link_pool ON affix_effect_link(source,mod_id);
        CREATE TABLE affix_effect_name(
            stat_id TEXT NOT NULL, realm TEXT NOT NULL, name TEXT NOT NULL, wording TEXT NOT NULL,
            PRIMARY KEY(stat_id,realm), UNIQUE(realm,name)
        ) WITHOUT ROWID;
        CREATE TABLE affix_effect_source(key TEXT PRIMARY KEY, data TEXT NOT NULL) WITHOUT ROWID;
    """)
    for key, en, tw in ASPECTS:
        matches = db.execute(
            """SELECT e.id, e.text, t.text FROM stats e JOIN stats t ON t.id=e.id
               WHERE e.realm='en' AND t.realm='tw' AND e.id GLOB 'explicit.effect_*'
               AND e.text=? AND t.text=?""",
            (f"Grants Level # {en}", f"賦予等級 # 的 {tw}")
        ).fetchall()
        (stat_id, en_wording, tw_wording), = matches
        db.executemany("INSERT INTO affix_effect_name VALUES(?,?,?,?)",
                       [(stat_id, "en", en, en_wording), (stat_id, "tw", tw, tw_wording)])
        for level, suffix in ((20, ""), (30, "30")):
            mod_id = f"Grants{key}AspectCrafted{suffix}"
            family, side, wording, ids, tags, weights = db.execute(
                """SELECT affix_group,side,ranges,verified_trade_ids,spawn_tags,spawn_weights
                   FROM affix_pool WHERE source='ModExplicit' AND id=?""", (mod_id,)
            ).fetchone()
            assert side == "Suffix" and json.loads(wording) == [en_wording.replace("#", str(level))]
            assert json.loads(ids) == [] and json.loads(tags) == ["default"] and json.loads(weights) == ["0"]
            db.execute("INSERT INTO affix_effect_link VALUES(?,?,?,?,?,?,?)",
                       (stat_id, "ModExplicit", mod_id, "beastcraft", family, side, level))
    db.execute("INSERT INTO affix_effect_source VALUES(?,?)", ("beastcraft", json.dumps({
        "references": REFERENCES,
        "game_version": "3.30",
        "requirements": ["CanHaveAspects", "open_suffix"],
        "inference": "A matching item effect alone does not prove beastcraft provenance or recipe eligibility."
    })))


def build(parent, output):
    source = parent / "catalog.sqlite"
    lock = json.loads((parent / "catalog.lock.json").read_text())
    assert digest(source) == lock["catalog_sha256"] == R6_SHA
    output.mkdir()
    names = ("catalog.sqlite", "sources.tsv", "grammar.json", "LICENSE-PathOfBuilding.md",
             "LICENSE-ExileAppraiser.txt", "LICENSE-Awakened-PoE-Trade.txt", "NOTICE.md")
    for name in names:
        shutil.copyfile(parent / name, output / name)
    shutil.copyfile(HERE.parent / "make_zip.py", output / "make_zip.py")
    target = output / "catalog.sqlite"
    with sqlite3.connect(target.resolve().as_uri(), uri=True) as db:
        populate(db)
        db.execute("ATTACH DATABASE ? AS r6", (source.resolve().as_uri() + "?mode=ro",))
        for table, in db.execute("SELECT name FROM r6.sqlite_master WHERE type='table'"):
            assert table.isidentifier()
            old = db.execute(f"SELECT COUNT(*) FROM r6.{table}").fetchone()
            new = db.execute(f"SELECT COUNT(*) FROM main.{table}").fetchone()
            assert old == new and db.execute(
                f"SELECT * FROM r6.{table} EXCEPT SELECT * FROM main.{table} LIMIT 1"
            ).fetchone() is None, table
        assert db.execute("PRAGMA integrity_check").fetchone() == ("ok",)
    lock["parent"] = {"version": lock["version"], "catalog_sha256": R6_SHA}
    lock["version"] = VERSION
    lock["catalog_sha256"] = digest(target)
    lock["aspect_affix"] = {"pool_links": 8, "distinct_official_ids": 4,
                           "references": REFERENCES, "script_sha256": digest(Path(__file__))}
    (output / "catalog.lock.json").write_text(json.dumps(lock, ensure_ascii=False, indent=2) + "\n")
    freeze = {key: lock[key] for key in ("parent", "version", "catalog_sha256", "aspect_affix")}
    (output / "freeze.json").write_text(json.dumps(freeze, ensure_ascii=False, indent=2) + "\n")
    return freeze


def normalized(text):
    return " ".join(unicodedata.normalize("NFKC", text).casefold().split())


def describe(db, stat_id):
    labels = [dict(row) for row in db.execute(
        "SELECT realm,name,wording FROM affix_effect_name WHERE stat_id=? ORDER BY realm", (stat_id,)
    )]
    if not labels:
        return None
    links = [dict(row) for row in db.execute(
        """SELECT source,mod_id,method,family,side,skill_level FROM affix_effect_link
           WHERE stat_id=? ORDER BY skill_level""", (stat_id,)
    )]
    source = json.loads(db.execute(
        "SELECT data FROM affix_effect_source WHERE key='beastcraft'"
    ).fetchone()[0])
    return {"stat_id": stat_id, "labels": labels, "source_profiles": links, "source_rules": source}


def lookup(db, phrase):
    text = normalized(phrase)
    for stat_id, name, wording in db.execute("SELECT stat_id,name,wording FROM affix_effect_name"):
        name = normalized(name)
        wording = normalized(wording)
        level = None
        if text not in (name, wording):
            token = r"(?P<level>[1-9][0-9]?)"
            alternatives = (
                re.escape(wording).replace(r"\ ", r"\s*" if not name.isascii() else r"\s+").replace(r"\#", token),
                rf"{token}\s*(?:等級|等|級)\s*{re.escape(name)}",
                rf"{re.escape(name)}\s*{token}\s*(?:等級|等|級)",
                rf"(?:level|lvl)\s+{token}\s+{re.escape(name)}",
            )
            matching = next((m for pattern in alternatives if (m := re.fullmatch(pattern, text))), None)
            if matching is None:
                continue
            level = int(matching["level"])
        result = describe(db, stat_id)
        result["condition"] = {"operator": "present" if level is None else "exact",
                               "skill_level": level}
        result["matching_beastcraft_levels"] = [
            row["skill_level"] for row in result["source_profiles"]
            if level is None or row["skill_level"] == level
        ]
        return result
    return None



def match(matcher, phrase):
    """Match delimited Aspect clauses and pass the remaining requirements to r5."""
    effects = []
    remaining = []
    for clause in re.split(r"[、，；;\n]", phrase):
        effect = lookup(matcher.db, clause)
        if effect is None:
            if clause.strip():
                remaining.append(clause)
        else:
            effects.append(effect)
    if not effects or remaining:
        result = matcher.match("、".join(remaining) if effects else phrase)
    else:
        result = {"base": None, "base_candidates": [], "conditions": [], "intent": "search",
                  "source_conditions": [], "leftover": "", "needs_confirmation": False, "reasons": []}
    result["granted_skills"] = effects
    return result

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=("build", "lookup", "describe", "match"))
    parser.add_argument("source", type=Path, help="Extracted r6 directory for build, SQLite file for lookup")
    parser.add_argument("target", help="Output directory, phrase or official effect ID")
    parser.add_argument("--realm", choices=("tw", "en"), default="tw")
    args = parser.parse_args()
    if args.mode == "build":
        result = build(args.source, Path(args.target))
    elif args.mode == "match":
        spec = importlib.util.spec_from_file_location("affix_r5", HERE.parent / "affix-audit" / "semantic.py")
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        matcher = module.Matcher(args.source, args.realm)
        try:
            result = match(matcher, args.target)
        finally:
            matcher.db.close()
    else:
        db = connect(args.source)
        try:
            result = (lookup if args.mode == "lookup" else describe)(db, args.target)
        finally:
            db.close()
    print(json.dumps(result, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
