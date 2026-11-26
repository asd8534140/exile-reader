#!/usr/bin/env python3
"""Verify cross-equipment semantic composition and bench source round trips."""
import json
from pathlib import Path
import sys

from verify_update import verify_pair

sys.path.insert(0,str(Path(__file__).resolve().parent.parent/"affix-audit"))
from semantic import Matcher


def check(db):
    assert db.execute("SELECT COUNT(*) FROM affix_vocabulary").fetchone()==(17,)
    assert db.execute("SELECT COUNT(*) FROM affix_bench_recipe").fetchone()==(6,)
    assert db.execute("SELECT COUNT(*) FROM terms WHERE origin='legacy'").fetchone()==(957,)
    path = Path(db.execute("PRAGMA database_list").fetchone()[2])
    matchers = {realm:Matcher(path,realm) for realm in ("en","tw")}
    examples = []
    try:
        for realm,phrase,base,target in [
            ("tw","釦釘手套 45火抗 35敏捷 攻速12%","釦釘手套",
             [("fire_resistance",45),("dexterity",35),("attack_speed",12)]),
            ("tw","術士長靴 跑速至少30 35電抗 50智慧","術士長靴",
             [("movement_speed",30),("lightning_resistance",35),("intelligence",50)]),
            ("tw","柴斧 120區域物理傷害 20全域物理傷害","柴斧",
             [("explicit_local_weapon_physical",120),("explicit_global_physical",20)]),
            ("en","Twilight Regalia with 60 cold resistance and 35 strength","Twilight Regalia",
             [("cold_resistance",60),("strength",35)]),
        ]:
            result = matchers[realm].match(phrase)
            assert result["base"]==base and not result["needs_confirmation"],result
            assert [(r["concept"],r["value"]) for r in result["conditions"]]==target,result
            examples.append({"phrase":phrase,"result":result})
        description = matchers["tw"].describe("pseudo.pseudo_total_cold_resistance")
        assert any("冰抗" in c["terms"] for c in description["concepts"])
        mana = matchers["en"].describe("crafted.stat_677564538")["bench_recipes"]
        assert [r["range"] for r in mana]==[[-4,-4],[-5,-5],[-7,-6]]
        assert all(r["side"]=="Prefix" and r["classes"]==["Rings","Amulets"] for r in mana)
        ambiguous = matchers["tw"].match("柴斧 物傷120")
        assert ambiguous["needs_confirmation"] and not ambiguous["conditions"]
        scoped = matchers["tw"].match("混沌持續傷害加成20")
        assert scoped["needs_confirmation"] and "混沌" in scoped["leftover"]
    finally:
        for matcher in matchers.values():
            matcher.db.close()
    return {"examples":examples,"bench_recipes":mana,"generic_ambiguity_preserved":True}


if __name__=="__main__":
    print(json.dumps(verify_pair(*(Path(p) for p in sys.argv[1:]),check),ensure_ascii=False,indent=2))
