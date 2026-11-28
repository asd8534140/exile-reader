#!/usr/bin/env python3
"""Check tier source links across weapons, armour and jewellery."""
import json
from pathlib import Path
import sys

from verify_update import verify_pair

sys.path.insert(0,str(Path(__file__).resolve().parent.parent/"affix-audit"))
from semantic import Matcher


def check(db):
    counts = db.execute("SELECT COUNT(*),COUNT(DISTINCT base_en) FROM affix_tier_source_evidence").fetchone()
    assert counts==(21747,237)
    linked = db.execute("""
        SELECT COUNT(*) FROM (
            SELECT DISTINCT base_en,stat_id,tier,item_level,roll_min,roll_max,side
            FROM affix_tier_source_evidence
        )
    """).fetchone()
    assert linked==(21674,)
    assert db.execute("""
        SELECT COUNT(*) FROM affix_tier_source_evidence e JOIN affix_pool p
        ON p.id=e.mod_id AND p.source=e.source AND p.item_level=e.item_level AND lower(p.side)=e.side
    """).fetchone()==(21747,)
    db_path=Path(db.execute("PRAGMA database_list").fetchone()[2])
    matcher=Matcher(db_path,"tw")
    samples={}
    try:
        for base,stat,expected in [
            ("Woodsplitter","explicit.stat_2375316951",(73,35,38)),
            ("Twilight Regalia","explicit.stat_3299347043",(86,175,189)),
            ("Spiked Gloves","explicit.stat_3299347043",(54,115,129)),
            ("Sorcerer Boots","explicit.stat_3299347043",(54,115,129)),
            ("Amethyst Ring","explicit.stat_3299347043",(44,100,114))
        ]:
            result=matcher.describe(stat,base)
            best=[r for r in result["tier_source_candidates"] if r["tier"]==1]
            assert best and all((r["item_level"],r["roll_min"],r["roll_max"])==expected for r in best),result
            samples[base]=best
    finally:
        matcher.db.close()
    return {"base_names":counts[1],"tier_rows_with_sources":linked[0],"samples":samples}


if __name__=="__main__":
    print(json.dumps(verify_pair(*(Path(p) for p in sys.argv[1:]),check),ensure_ascii=False,indent=2))
