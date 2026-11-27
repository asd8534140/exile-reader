#!/usr/bin/env python3
"""Add reviewed unconditional ailment avoidance concepts to the format-2 catalog."""
import argparse
import json
from pathlib import Path

from package import extend

PARENT = "ce560e1d05ba2d8f0c1fb9faac6b41a665d2183cb1d1093ba2fa339d0e0e1e56"
VERSION = "gpt-pure-3.30-2026.11.27-handoff.13"
REFERENCES = [
    "https://poedb.tw/us/Avoid_elemental_ailment",
    "https://poedb.tw/us/Avoidance",
    "https://poedb.tw/us/Bleeding",
]
CONCEPTS = (
    ("avoid_elemental_ailments", "3005472710", "Elemental Ailments", "元素異常狀態",
     ("避免元素異常狀態", "避免元素異常", "avoid elemental ailments")),
    ("avoid_bleeding", "1618589784", "Bleeding", "流血",
     ("避免流血", "avoid bleeding")),
    ("avoid_poisoned", "4053951709", "being Poisoned", "被中毒",
     ("避免被中毒", "避免中毒", "avoid being poisoned", "avoid poison")),
    ("avoid_ignited", "1783006896", "being Ignited", "被點燃",
     ("避免被點燃", "避免點燃", "avoid being ignited", "avoid ignite")),
    ("avoid_shocked", "1871765599", "being Shocked", "被感電",
     ("避免被感電", "避免感電", "avoid being shocked", "avoid shock")),
)


def populate(db):
    db.execute("CREATE TABLE affix_avoidance_vocabulary(concept TEXT PRIMARY KEY,data TEXT NOT NULL) WITHOUT ROWID")
    evidence = {}
    for concept, suffix, en, tw, aliases in CONCEPTS:
        stat_id = "explicit.stat_" + suffix
        wording = {"en": "#% chance to Avoid " + en, "tw": "#% 機率避免" + tw}
        actual = dict(db.execute("SELECT realm,text FROM stats WHERE id=?", (stat_id,)))
        assert actual == wording, (stat_id, actual)
        sources = dict(db.execute("""
            SELECT source,COUNT(*) FROM affix_pool p
            WHERE EXISTS (SELECT 1 FROM json_each(p.verified_trade_ids) WHERE value=?)
            GROUP BY source ORDER BY source
        """, (stat_id,)))
        assert sources.get("ModExplicit", 0)>0,stat_id
        entry = {"key": concept, "terms": aliases, "measure": "percent",
                 "domain": "explicit_unconditional_ailment_avoidance", "ids": [stat_id],
                 "whole_percent_clause": True}
        db.execute("INSERT INTO affix_avoidance_vocabulary VALUES(?,?)",
                   (concept, json.dumps(entry, ensure_ascii=False)))
        evidence[concept] = {"id": stat_id, "wording": wording, "pool_sources": sources}
    return {"counts": {"concepts": len(CONCEPTS), "aliases": sum(len(row[4]) for row in CONCEPTS),
                       "bilingual_wordings": 2 * len(CONCEPTS)}, "sources": evidence}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("parent", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    print(json.dumps(extend(args.parent,args.output,PARENT,VERSION,"ailment_avoidance",populate,REFERENCES),
                     ensure_ascii=False, indent=2))
