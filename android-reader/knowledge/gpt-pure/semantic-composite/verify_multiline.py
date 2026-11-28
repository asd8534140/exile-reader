#!/usr/bin/env python3
"""Verify ordered official multiline blocks and their existing pool evidence."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher


def verify(database):
    matchers={realm:CompositeMatcher(database,realm) for realm in ("tw","en")}
    by_realm={}
    cases=[]
    reverse={}
    try:
        for realm,matcher in matchers.items():
            dictionary=matcher.affixes.multiline_wordings
            counts={count:0 for count in range(3)}
            for template,ids in dictionary.items():
                count=template.count("#")
                phrase=template.replace("#","731",1).replace("#","947",1)
                result=matcher.match(phrase)
                condition,=result["conditions"]
                assert not result["leftover"] and result["base"] is None,(template,result)
                assert ids<=set(condition["official_ids"]),(template,result)
                if count:
                    assert condition["official_template"]==template,(template,result)
                    assert [abs(field["value"]) for field in condition["fields"]]==[731,947][:count],result
                    assert result["needs_confirmation"],result
                counts[count]+=1
            by_realm[realm]={"by_placeholder_count":counts,
                             "template_id_pairs":sum(map(len,dictionary.values()))}
        samples=(
            ("tw","幽魂有基礎持續時間 20 秒\n幽魂不能在區域間穿梭","explicit.stat_1210937073",[20]),
            ("en","Raised Spectres have a Base Duration of 30 seconds\nSpectres do not travel between Areas",
             "explicit.stat_1210937073",[30]),
            ("tw","脊弓、+1 聖潔妖精的最大數量\n+1 召喚聖潔妖精數量、攻速20%以上",
             "explicit.stat_13590525",[1,1]),
            ("tw","幻靈武器的最大數量加倍\n無法擁有幻靈武器以外的召喚物","explicit.stat_56473917|1",[]),
            ("en","Gain Added Spell Damage equal to 90% of Damage of Equipped Wand\n"
                  "If two Wands are Equipped, each contributes half as much Added Damage",
             "explicit.stat_1274429432",[90]),
        )
        for realm,phrase,stat_id,values in samples:
            result=matchers[realm].match(phrase)
            first=result["conditions"][0]
            assert stat_id in first["official_ids"] and not result["leftover"],result
            assert [field["value"] for field in first.get("fields",[])]==values,result
            if stat_id=="explicit.stat_13590525":
                assert [field["line"] for field in first["fields"]]==[1,2]
                assert result["base"]=="脊弓"
                other=result["conditions"][1]
                assert (other["concept"],other["operator"],other["value"])==("attack_speed","min",20)
            cases.append({"realm":realm,"phrase":phrase,"result":result})
        for phrase in ("生命70以上\n火抗12以上",
                       "幽魂有基礎持續時間 20 秒\n幽魂不能在區域間穿梭、或者生命70以上"):
            result=matchers["tw"].match(phrase)
            assert not any(c["domain"]=="official_multiline" for c in result["conditions"]),result
            cases.append({"realm":"tw","phrase":phrase,"result":result})
        for ident,pool_id in (
            ("explicit.stat_1210937073","SpectreHaveBaseDurationUnique__1"),
            ("explicit.stat_13590525","AdditionalSacredWispUnique__1"),
            ("explicit.stat_56473917|1","DoubleMinionLimitsUnique_1"),
        ):
            result=matchers["tw"].affixes.describe(ident)
            assert {row["realm"] for row in result["official_wordings"]}=={"tw","en"}
            pool=result["raw_pool_evidence"]+result["wording_pool_links"]
            records=[row for row in pool if row.get("id",row.get("mod_id"))==pool_id]
            assert records,(ident,result)
            reverse[ident]={"wordings":result["official_wordings"],"pool_rows":records}
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()
    return {"coverage":by_realm,"cases":cases,"reverse":reverse}


if __name__=="__main__":
    print(json.dumps(verify(Path(sys.argv[1])),ensure_ascii=False,indent=2))
