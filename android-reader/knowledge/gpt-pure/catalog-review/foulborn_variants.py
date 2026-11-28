#!/usr/bin/env python3
"""Freeze reviewed Foulborn replacement stats without altering older tables."""
import argparse
import json
from pathlib import Path

from package import extend

PARENT = "638d015a11dce6e8389a1dc62eecf6011b16a5e7c50c5cdae2b6ad1b2e764cb0"
VERSION = "gpt-pure-3.30-2026.11.27-handoff.15"
REFERENCE = {
    "Stormshroud": "https://poedb.tw/tw/Stormshroud",
    "Ancestral Vision": "https://poedb.tw/tw/Ancestral_Vision",
}
VARIANTS = (
    ("Stormshroud", "explicit.stat_3668351662", 10, 15, "lightning_resistance", True),
    ("Stormshroud", "explicit.stat_2527686725", 25, 50, "shock_avoidance_conversion", False),
    ("Ancestral Vision", "explicit.stat_3680664274", 5, 10, "dexterity", True),
    ("Ancestral Vision", "explicit.stat_860891010", 50, 50, "suppression_avoidance_conversion", False),
    ("Ancestral Vision", "explicit.stat_4116705863", 3, 5, "suppression_avoidance_conversion", False),
)
ALIASES = (
    ("Stormshroud", "tw", "敵人感電持續時間", "explicit.stat_3668351662"),
    ("Stormshroud", "tw", "感電效果", "explicit.stat_2527686725"),
    ("Stormshroud", "en", "shock duration on enemies", "explicit.stat_3668351662"),
    ("Stormshroud", "en", "shock effect", "explicit.stat_2527686725"),
    ("Ancestral Vision", "tw", "法壓", "explicit.stat_3680664274"),
    ("Ancestral Vision", "tw", "200% 護甲防禦", "explicit.stat_860891010"),
    ("Ancestral Vision", "tw", "額外阻止壓抑傷害", "explicit.stat_4116705863"),
    ("Ancestral Vision", "en", "spell suppression", "explicit.stat_3680664274"),
    ("Ancestral Vision", "en", "defend with 200% armour", "explicit.stat_860891010"),
    ("Ancestral Vision", "en", "suppressed damage prevented", "explicit.stat_4116705863"),
)


def populate(db):
    db.execute("""CREATE TABLE unique_foulborn_variant(
        target TEXT NOT NULL, stat_id TEXT NOT NULL, minimum INTEGER NOT NULL,
        maximum INTEGER NOT NULL, replaces TEXT NOT NULL,
        retains_original INTEGER NOT NULL CHECK(retains_original IN (0,1)),
        reference TEXT NOT NULL, PRIMARY KEY(target,stat_id)
    ) WITHOUT ROWID""")
    db.execute("""CREATE TABLE unique_foulborn_alias(
        target TEXT NOT NULL, realm TEXT NOT NULL, alias TEXT NOT NULL,
        stat_id TEXT NOT NULL, PRIMARY KEY(target,realm,alias)
    ) WITHOUT ROWID""")
    for target, stat_id, low, high, replaces, retains in VARIANTS:
        words = dict(db.execute("SELECT realm,text FROM stats WHERE id=?", (stat_id,)))
        assert words.keys() == {"tw", "en"}, stat_id
        assert words["tw"].count("#") == 1 and words["en"].count("#") == 1
        db.execute("INSERT INTO unique_foulborn_variant VALUES(?,?,?,?,?,?,?)",
                   (target,stat_id,low,high,replaces,retains,REFERENCE[target]))
    for row in ALIASES:
        assert row[3] in {variant[1] for variant in VARIANTS if variant[0] == row[0]}
        db.execute("INSERT INTO unique_foulborn_alias VALUES(?,?,?,?)", row)
    return {"counts":{"reviewed_variants":len(VARIANTS),
                      "official_stat_ids":len({row[1] for row in VARIANTS}),
                      "retaining_original_mechanism":sum(row[5] for row in VARIANTS),
                      "reviewed_aliases":len(ALIASES)}}


if __name__ == "__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("parent",type=Path)
    parser.add_argument("output",type=Path)
    args=parser.parse_args()
    print(json.dumps(extend(args.parent,args.output,PARENT,VERSION,"foulborn_variants",populate,
                            list(REFERENCE.values())),ensure_ascii=False,indent=2))
