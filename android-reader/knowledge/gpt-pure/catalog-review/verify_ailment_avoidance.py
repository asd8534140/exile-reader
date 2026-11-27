#!/usr/bin/env python3
"""Verify installed avoidance vocabulary, trade binding and actual package rollback."""
import json
from pathlib import Path
import sys

from ailment_avoidance import CONCEPTS
from verify_update import verify_pair

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "semantic-composite"))
from trade_preview import CompositeMatcher, preview


def check(db):
    assert db.execute("SELECT COUNT(*) FROM terms WHERE origin='legacy'").fetchone() == (957,)
    assert db.execute("SELECT COUNT(*) FROM affix_damage_endpoint_pool").fetchone() == (36,)
    assert db.execute("SELECT COUNT(*) FROM affix_avoidance_vocabulary").fetchone() == (5,)
    path = Path(db.execute("PRAGMA database_list").fetchone()[2])
    matchers = {realm: CompositeMatcher(path, realm) for realm in ("tw", "en")}
    cases = (
        ("tw","盾、避免元素異常至少32%、生命至少76",
         {"explicit.stat_3005472710":32,"pseudo.pseudo_total_life":76}),
        ("tw","鞋子、避免流血至少13%、跑速至少27%",
         {"explicit.stat_1618589784":13,"explicit.stat_2250533757":27}),
        ("en","Boots; avoid being poisoned at least 13%; fire resistance at least 26%",
         {"explicit.stat_4053951709":13,"pseudo.pseudo_total_fire_resistance":26}),
        ("tw","手套、避免感電至少18%、避免點燃至少14%",
         {"explicit.stat_1871765599":18,"explicit.stat_1783006896":14}),
        ("tw","鞋子、迷蹤時避免元素異常至少25%",None),
        ("en","Boots; avoid being shocked at least 18% while chilled",None),
        ("tw","鞋子、免疫感電",None),
        ("tw","鞋子、減少感電效果至少20%",None),
        ("tw","鞋子、避免流血至少15",None),
    )
    evidence = []
    try:
        for realm,phrase,expected in cases:
            result = preview(matchers[realm],phrase)
            if expected is None:
                assert result["trade_json"] is None, result
                assert not any(c["concept"].startswith("avoid_") for c in result["parsed"]["conditions"]),result
            else:
                assert result["trade_json"] and not result["reasons"],result
                entries=result["trade_json"]["query"]["stats"][0]["filters"]
                assert {row["id"]:row["value"]["min"] for row in entries} == expected,result
            evidence.append(result)
        for key,suffix,_,_,_ in CONCEPTS:
            result=matchers["tw"].affixes.describe("explicit.stat_"+suffix)
            assert {row["realm"] for row in result["official_wordings"]} == {"tw","en"}
            assert key in {entry["key"] for entry in result["concepts"]}
            assert result["raw_pool_evidence"]
        shield=matchers["en"].affixes.describe("explicit.stat_3005472710")
        top,=[row for row in shield["raw_pool_evidence"] if row["id"]=="ChanceToAvoidElementalStatusAilments4"]
        assert top["item_level"]==73 and top["side"]=="Suffix"
        assert top["ranges"]==["(31-35)% chance to Avoid Elemental Ailments"]
        assert list(zip(top["spawn_tags"],top["spawn_weights"]))==[("shield","1000"),("default","0")]
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()
    return {"cases":evidence,"reverse_stat_ids":len(CONCEPTS),"natural_shield_source_example":top}


if __name__=="__main__":
    print(json.dumps(verify_pair(*(Path(arg) for arg in sys.argv[1:]),check),ensure_ascii=False,indent=2))
