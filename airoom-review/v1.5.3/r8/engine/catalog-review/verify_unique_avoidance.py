#!/usr/bin/env python3
"""Check installed build context, version-specific limits and actual rollback."""
import json
from pathlib import Path
import sys

from verify_update import verify_pair

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "semantic-composite"))
from trade_preview import CompositeMatcher, preview


def check(db):
    assert db.execute("SELECT COUNT(*) FROM terms WHERE origin='legacy'").fetchone() == (957,)
    assert db.execute("SELECT COUNT(*) FROM unique_avoidance_profile").fetchone() == (2,)
    assert db.execute("SELECT COUNT(*) FROM affix_avoidance_vocabulary").fetchone() == (5,)
    path = Path(db.execute("PRAGMA database_list").fetchone()[2])
    matchers = {realm:CompositeMatcher(path, realm) for realm in ("tw","en")}
    cases = (
        ("tw","風暴籠罩、未腐化","explicit.stat_1871765599",100,2,True),
        ("en","Stormshroud; corrupted","explicit.stat_1871765599",100,2,True),
        ("tw","先祖預視、物等至少80","explicit.stat_3680664274",50,3,True),
        ("en","Ancestral Vision; uncorrupted","explicit.stat_3680664274",50,3,True),
        ("tw","風暴籠罩、穢生、免疫感電","explicit.stat_1871765599",100,2,False),
        ("en","Ancestral Vision or Stormshroud",None,None,0,False),
    )
    results=[]
    try:
        for realm,phrase,stat_id,scale,replacements,allowed in cases:
            outcome=preview(matchers[realm],phrase)
            assert bool(outcome["trade_json"])==allowed,outcome
            context=outcome["unique_build_context"]
            if stat_id is None:
                assert context is None,outcome
            else:
                assert context["input_stat"]==stat_id and context["scale_percent"]==scale,context
                assert len(context["foulborn"])==replacements,context
                assert context["separate_from_item_filters"],context
                if allowed:
                    assert not outcome["trade_json"]["query"]["stats"][0]["filters"],outcome
            results.append(outcome)
        original=preview(matchers["tw"],"盾、避免元素異常至少31%、生命至少70")
        assert original["trade_json"] is not None and original["unique_build_context"] is None,original
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()
    return {"cases":results,"original_avoidance_trade_still_available":True}


if __name__=="__main__":
    print(json.dumps(verify_pair(*(Path(arg) for arg in sys.argv[1:]),check),ensure_ascii=False,indent=2))
