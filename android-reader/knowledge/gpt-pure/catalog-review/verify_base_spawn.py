#!/usr/bin/env python3
"""Verify ordered weights and real package rollback against the locked catalogs."""
import json
from pathlib import Path
import sys

from base_spawn import first_matching_weight
from verify_update import verify_pair

sys.path.insert(0,str(Path(__file__).resolve().parent.parent/"affix-audit"))
from semantic import Matcher


def check(db):
    assert first_matching_weight({"weapon","default"},["weapon","default"],["0","1000"])==("weapon",0)
    assert first_matching_weight({"ring","default"},["weapon","default"],["0","1000"])==("default",1000)
    assert first_matching_weight({"ring","default"},["weapon"],["250"])==(None,None)
    assert db.execute("SELECT COUNT(*) FROM affix_verified_base_tags").fetchone()==(8,)
    assert db.execute("SELECT COUNT(*),SUM(raw_weight>0),SUM(raw_weight=0) FROM affix_tier_spawn_check").fetchone()==(626,624,2)
    assert db.execute("SELECT COUNT(*) FROM terms WHERE origin='legacy'").fetchone()==(957,)
    matcher=Matcher(Path(db.execute("PRAGMA database_list").fetchone()[2]),"tw")
    examples={}
    try:
        for base in ("Spine Bow","Woodsplitter"):
            crit=matcher.describe("explicit.stat_3556824919",base)
            t2={row["mod_id"]:row["unmodified_base_spawn"]["raw_weight"]
                for row in crit["tier_source_candidates"] if row["tier"]==2}
            assert t2=={"CriticalMultiplier5":0,"LocalCriticalMultiplier5":1000},t2
            examples[base]=t2
        bone=matcher.describe("explicit.stat_3091578504","Bone Ring")
        high=[item for item in bone["tier_source_candidates"] if item["tier"]==1]
        assert len(high)==1 and high[0]["item_level"]==40
        assert (high[0]["roll_min"],high[0]["roll_max"],high[0]["side"])==(14,16,"suffix")
        assert high[0]["unmodified_base_spawn"]=={"matched_tag":"ring_can_roll_minion_modifiers","raw_weight":2000}
        examples["Bone Ring"]=high
        result=matcher.match("紫晶戒指能洗T1生命")
        assert result["conditions"][0]["tier_spawn_evidence"][0]["raw_weight"]>0,result
        examples["craft_phrase"]=result
        other=matcher.describe("explicit.stat_3556824919","Convening Wand")
        assert other["tier_source_candidates"]
        assert not any("unmodified_base_spawn" in c for c in other["tier_source_candidates"])
    finally:
        matcher.db.close()
    return {"bases":8,"evaluations":626,"positive":624,"zero":2,"examples":examples}


if __name__=="__main__":
    print(json.dumps(verify_pair(*(Path(p) for p in sys.argv[1:]),check),ensure_ascii=False,indent=2))
