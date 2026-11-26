#!/usr/bin/env python3
"""Verify both endpoint semantics and the installed natural-generation evidence."""
import json
from pathlib import Path
import sys

from damage_endpoints import BASES,STAT_ID
from verify_update import verify_pair

sys.path.insert(0,str(Path(__file__).resolve().parent.parent/"semantic-composite"))
from match import CompositeMatcher


def check(db):
    assert db.execute("SELECT COUNT(*) FROM terms WHERE origin='legacy'").fetchone()==(957,)
    assert db.execute("SELECT COUNT(*),SUM(raw_weight>0),SUM(raw_weight=0) "
                      "FROM affix_damage_endpoint_pool").fetchone()==(36,18,18)
    database=Path(db.execute("PRAGMA database_list").fetchone()[2])
    matchers={realm:CompositeMatcher(database,realm) for realm in ("tw","en")}
    coverage={}
    examples=[]
    pool={}
    try:
        for realm,composite in matchers.items():
            matcher=composite.affixes
            for template,ids in matcher.endpoint_wordings.items():
                phrase=template.replace("#","731",1).replace("#","947",1)
                result=matcher.match(phrase)
                condition,=result["conditions"]
                assert condition["official_template"]==template and set(condition["official_ids"])==ids
                assert (condition["operator"],condition["values"])==("exact_pair",[731,947]),result
                assert not result["leftover"] and result["base"] is None,result
                assert result["needs_confirmation"]==(len(ids)>1),result
            coverage[realm]={"templates":len(matcher.endpoint_wordings),
                             "template_id_pairs":sum(map(len,matcher.endpoint_wordings.values()))}
        cases=(
            ("tw","脊弓、附加 35 至 77 物理傷害 (部分)、攻速20%以上","脊弓",STAT_ID,"exact_pair",[35,77],None),
            ("tw","弓攻擊附加 20 至 5 閃電傷害",None,"explicit.stat_1040269876","unresolved_pair",[20,5],"reversed_endpoints"),
            ("tw","弓攻擊附加 5 至 20 閃電傷害以上",None,"explicit.stat_1040269876","unresolved_pair",[5,20],"comparison_scope"),
            ("tw","每3玩家等級法術附加8至12物理傷害",None,"explicit.stat_1092545959","exact_pair",[8,12],None),
            ("en","Adds 18 to 42 Physical Damage",None,"explicit.stat_960081730","exact_pair",[18,42],None),
            ("en","Adds 18 to 42 Physical Damage (Local) or more",None,STAT_ID,"unresolved_pair",[18,42],"comparison_scope"),
        )
        for realm,phrase,base,stat_id,operator,values,issue in cases:
            result=matchers[realm].match(phrase)
            first=result["conditions"][0]
            assert result["base"]==base and not result["leftover"],result
            assert (first["operator"],first["values"],first.get("pair_issue"))==(operator,values,issue),result
            assert stat_id in first["official_ids"] and all(not sid.startswith("pseudo.") for sid in first["official_ids"])
            if base:
                other=result["conditions"][1]
                assert (other["concept"],other["operator"],other["value"])==("attack_speed","min",20),result
            examples.append({"realm":realm,"phrase":phrase,"result":result})
        for base in BASES:
            result=matchers["tw"].affixes.describe(STAT_ID,base)
            assert {word["realm"] for word in result["official_wordings"]}=={"tw","en"}
            rows=result["damage_endpoint_pool"]
            positive=[row for row in rows if row["raw_weight"]>0]
            assert len(rows)==18 and [row["tier"] for row in positive]==list(range(1,10))
            best=positive[0]
            fields=("item_level","lower_min","lower_max","upper_min","upper_max","matched_tag","raw_weight")
            assert tuple(best[key] for key in fields)==(77,34,47,72,84,"two_hand_weapon",200),best
            assert all(row["side"]=="Prefix" for row in rows)
            assert all(row["matched_tag"]=="default" for row in rows if row["raw_weight"]==0)
            pool[base]={"official_wordings":result["official_wordings"],"tiers":rows}
        assert not matchers["en"].affixes.describe(STAT_ID,"Amethyst Ring")["damage_endpoint_pool"]
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()
    return {"coverage":coverage,"cases":examples,"base_pool":pool}


if __name__=="__main__":
    print(json.dumps(verify_pair(*(Path(p) for p in sys.argv[1:]),check),ensure_ascii=False,indent=2))
