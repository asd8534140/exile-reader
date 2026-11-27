#!/usr/bin/env python3
"""Freeze two unique jewel mechanics that affect ailment searches."""
import argparse
import json
from pathlib import Path

from package import extend

PARENT = "fd509177036b21145973ce9c23692a3d29486d775821e98dc733d99af79bc217"
VERSION = "gpt-pure-3.30-2026.11.27-handoff.14"
PROFILES = (
    {
        "en": "Stormshroud", "tw": "風暴籠罩",
        "mechanism_stat": "explicit.stat_2543019543",
        "source_mod": "ShockAvoidanceAllElementalAilmentsUnique__1",
        "input_stat": "explicit.stat_1871765599",
        "input_concept": "avoid_shocked",
        "foulborn": [
            {"replaced": "lightning_resistance", "replacement": "enemy_shock_duration", "retains_conversion": True},
            {"replaced": "shock_avoidance_conversion", "replacement": "increased_shock_effect", "retains_conversion": False},
        ],
        "reference": "https://poedb.tw/tw/Stormshroud",
    },
    {
        "en": "Ancestral Vision", "tw": "先祖預視",
        "mechanism_stat": "explicit.stat_2401345409",
        "source_mod": "ModifiersToSuppressionApplyToAilmentAvoidUnique__1",
        "input_stat": "explicit.stat_3680664274",
        "input_concept": "spell_suppression",
        "foulborn": [
            {"replaced": "dexterity", "replacement": "spell_suppression_chance", "retains_conversion": True},
            {"replaced": "suppression_avoidance_conversion", "replacement": "suppression_armour_conversion", "retains_conversion": False},
            {"replaced": "suppression_avoidance_conversion", "replacement": "more_suppressed_damage_prevented", "retains_conversion": False},
        ],
        "reference": "https://poedb.tw/tw/Ancestral_Vision",
    },
)


def populate(db):
    db.execute("CREATE TABLE unique_avoidance_profile(target TEXT PRIMARY KEY,data TEXT NOT NULL) WITHOUT ROWID")
    for profile in PROFILES:
        for realm, base in (("tw", "翠綠珠寶"), ("en", "Viridian Jewel")):
            assert db.execute(
                "SELECT DISTINCT base FROM items WHERE realm=? AND kind='unique' AND name=?",
                (realm, profile[realm]),
            ).fetchall() == [(base,)]
        ids = (profile["mechanism_stat"],profile["input_stat"])
        wordings = {}
        for ident in ids:
            words=dict(db.execute("SELECT realm,text FROM stats WHERE id=?", (ident,)))
            assert words.keys() == {"tw","en"},ident
            wordings[ident]=words
        effects,=db.execute("""
            SELECT ranges FROM affix_pool p WHERE p.source='ModItemExclusive' AND p.id=?
            AND EXISTS (SELECT 1 FROM json_each(p.verified_trade_ids) WHERE value=?)
        """, (profile["source_mod"],profile["mechanism_stat"])).fetchone()
        pool_effect,=json.loads(effects)
        recorded = wordings[profile["mechanism_stat"]]["en"]
        scale=50 if "#" in recorded else 100
        assert recorded.replace("#",str(scale)) == pool_effect,profile["en"]
        row=dict(profile, scale_percent=scale, wordings=wordings, pool_effect=pool_effect)
        db.execute("INSERT INTO unique_avoidance_profile VALUES(?,?)",
                   (profile["en"],json.dumps(row,ensure_ascii=False)))
    return {"counts":{"unique_profiles":len(PROFILES),
                      "foulborn_replacements":sum(len(x["foulborn"]) for x in PROFILES)}}


if __name__ == "__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("parent",type=Path)
    parser.add_argument("output",type=Path)
    args=parser.parse_args()
    print(json.dumps(extend(args.parent,args.output,PARENT,VERSION,"unique_avoidance",populate,
                            [x["reference"] for x in PROFILES]), ensure_ascii=False,indent=2))
