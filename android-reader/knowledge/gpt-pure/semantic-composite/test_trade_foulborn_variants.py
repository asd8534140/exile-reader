#!/usr/bin/env python3
"""New combinations and negative cases for reviewed Foulborn variants."""
import json
from pathlib import Path
import sys

sys.path.insert(0,str(Path(__file__).resolve().parent))
from match import CompositeMatcher
from trade_preview import preview


def run(database):
    cases = (
        ("tw","風暴籠罩、穢生、感電效果至少30%、未腐化",True,"explicit.stat_2527686725"),
        ("en","Ancestral Vision; foulborn; spell suppression 8% or more",True,"explicit.stat_3680664274"),
        ("tw","先祖預視、穢生、額外阻止壓抑傷害4%",True,"explicit.stat_4116705863"),
        ("en","Stormshroud; foulborn; 12% increased Shock Duration on Enemies",True,"explicit.stat_3668351662"),
        ("tw","先祖預視、穢生、額外阻止壓抑傷害6%",False,None),
        ("tw","先祖預視、穢生、法壓8%、額外阻止壓抑傷害4%",False,None),
        ("tw","先祖預視、非穢生、額外阻止壓抑傷害4%",False,None),
        ("tw","翠綠珠寶、感電效果至少30%",False,None),
    )
    outputs=[]
    for realm, phrase, complete, stat_id in cases:
        matcher=CompositeMatcher(database,realm)
        try: result=preview(matcher,phrase)
        finally: matcher.affixes.db.close()
        assert (result["trade_json"] is not None) == complete, phrase
        if stat_id:
            assert result["trade_json"]["query"]["stats"][0]["filters"][0]["id"] == stat_id
        outputs.append(result)
    return outputs


if __name__ == "__main__":
    print(json.dumps({"cases":run(Path(sys.argv[1]))},ensure_ascii=False,indent=2))
