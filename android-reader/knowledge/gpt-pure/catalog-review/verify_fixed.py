#!/usr/bin/env python3
"""Exercise fixed wording candidates, source boundaries and format-2 rollback."""
import json
from pathlib import Path
import sys

from fixed_wording import template
from verify_update import verify_pair

sys.path.insert(0,str(Path(__file__).resolve().parent.parent/"affix-audit"))
from semantic import Matcher


def check(db):
    assert template("gain -2.5% effect")=="gain -#% effect"
    assert template("gain +1 charge every 8 seconds") is None
    assert template("gain (1-2) charges") is None
    assert db.execute("SELECT COUNT(*) FROM affix_fixed_wording").fetchone()==(85,)
    assert dict(db.execute("SELECT evidence,COUNT(*) FROM affix_fixed_wording GROUP BY evidence"))=={
        "poedb_corroborated_wording":2,"wording_candidate":83}
    assert db.execute("""
        SELECT COUNT(*) FROM affix_fixed_wording f
        JOIN stats tw ON tw.id=f.stat_id AND tw.realm='tw'
        JOIN stats en ON en.id=f.stat_id AND en.realm='en'
    """).fetchone()==(85,)
    assert db.execute("SELECT COUNT(*) FROM terms WHERE origin='legacy'").fetchone()==(957,)
    matcher=Matcher(Path(db.execute("PRAGMA database_list").fetchone()[2]),"tw")
    try:
        unleash=matcher.describe("explicit.stat_1264919148")["fixed_wording_candidates"]
        bleed=matcher.describe("explicit.stat_1519615863")["fixed_wording_candidates"]
        assert any(r["evidence"]=="poedb_corroborated_wording" and r["item_level"]==80 for r in unleash)
        assert any(r["evidence"]=="wording_candidate" for r in bleed)
        assert not any(r["evidence"]=="poedb_corroborated_wording" for r in bleed)
    finally:
        matcher.db.close()
    return {"corroborated":2,"candidate_only":83,"unleash":unleash,"bleed_candidates":len(bleed)}


if __name__=="__main__":
    print(json.dumps(verify_pair(*(Path(p) for p in sys.argv[1:]),check),ensure_ascii=False,indent=2))
