#!/usr/bin/env python3
"""Exercise scoped conditions on the installed catalog before rolling back."""
import json
from pathlib import Path
import sys

from scoped_stats import EFFECTS
from verify_update import verify_pair

sys.path.insert(0,str(Path(__file__).resolve().parent.parent/"affix-audit"))
from semantic import Matcher


def check(db):
    assert db.execute("SELECT COUNT(*) FROM affix_scoped_vocabulary").fetchone()==(9,)
    assert db.execute("SELECT COUNT(*) FROM terms WHERE origin='legacy'").fetchone()==(957,)
    database=Path(db.execute("PRAGMA database_list").fetchone()[2])
    cases=(
        ("tw","骸骨之戒 召喚物傷害35以上 召喚物攻擊與施放速度14以上 生命70以上",
         [("minion_damage","min",35,None),("minion_attack_cast_speed","min",14,None),
          ("maximum_life","min",70,None)],""),
        ("tw","35以上火抗",[("fire_resistance","min",35,None)],""),
        ("tw","火焰持續傷害加成-5至-2%",[("fire_dot_multiplier","range",-5,-2)],""),
        ("tw","非異常狀態混沌持續傷害加成20%以上",[("non_ailment_chaos_dot_multiplier","min",20,None)],""),
        ("tw","火焰持續傷害加成12以上 閃電持續傷害加成5以上 召喚物攻擊速度10%",
         [("fire_dot_multiplier","min",12,None)],"閃電持續傷害加成5以上 召喚物攻擊速度10%"),
        ("tw","持續傷害加成≥10",[("dot_multiplier","min",10,None)],""),
        ("en","Vile Staff cold dot multi at least 12",[("cold_dot_multiplier","min",12,None)],""),
        ("en","minion movement speed less than 12",[("minion_movement_speed","lt",12,None)],""),
    )
    matchers={realm:Matcher(database,realm) for realm in ("tw","en")}
    examples=[]
    try:
        for realm,phrase,expected,leftover in cases:
            result=matchers[realm].match(phrase)
            actual=[(c["concept"],c["operator"],c["value"],c.get("upper")) for c in result["conditions"]]
            assert (actual,result["leftover"],result["needs_confirmation"])==(expected,leftover,bool(leftover)),result
            examples.append({"realm":realm,"phrase":phrase,"result":result})
        for key,ident,en,tw,_ in EFFECTS:
            reverse=matchers["tw"].describe("explicit.stat_"+ident)
            assert any(row["key"]==key for row in reverse["concepts"]),key
            words={(row["realm"],row["text"]) for row in reverse["official_wordings"]}
            assert {("en",en),("tw",tw)}<=words,words
    finally:
        for matcher in matchers.values():
            matcher.db.close()
    return {"reverse_stat_ids":len(EFFECTS),"examples":examples}


if __name__=="__main__":
    print(json.dumps(verify_pair(*(Path(p) for p in sys.argv[1:]),check),ensure_ascii=False,indent=2))
