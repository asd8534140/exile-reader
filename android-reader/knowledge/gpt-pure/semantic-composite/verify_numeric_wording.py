#!/usr/bin/env python3
"""Check numeric matches against the existing bilingual templates and generation pool."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher


def verify(database):
    matchers={realm:CompositeMatcher(database,realm) for realm in ("tw","en")}
    coverage={}
    samples=[]
    sources=[]
    try:
        for realm,composite in matchers.items():
            matcher=composite.affixes
            for template,ids in matcher.numeric_wordings.items():
                result=matcher.match(template.replace("#","731"))
                condition,=result["conditions"]
                assert set(condition["official_ids"])==ids,(template,result)
                assert condition["domain"]=="official_numeric" and condition["official_template"]==template
                assert abs(condition["value"])==731 and condition["operator"]=="exact"
                assert result["base"] is None and not result["leftover"],(template,result)
                assert result["needs_confirmation"]==(len(ids)>1)
            coverage[realm]={"templates":len(matcher.numeric_wordings),
                             "template_id_pairs":sum(map(len,matcher.numeric_wordings.values()))}

        cases=(
            ("tw","紫晶戒指、+70 最大生命、三抗總和39以上","紫晶戒指",
             [("exact",70,"explicit.stat_3299347043"),("min",39,"pseudo.pseudo_total_elemental_resistance")],True),
            ("tw","+12% 壓抑法術傷害率以上",None,[("min",12,"explicit.stat_3680664274")],True),
            ("tw","-12% 壓抑法術傷害率",None,[],True),
            ("tw","增加 25% 護甲、閃避與能量護盾 (部分)",None,[("exact",25,"explicit.stat_3523867985")],True),
            ("en","20% increased Projectile Speed or less",None,[("max",20,"explicit.stat_3759663284")],True),
            ("en","right ring slot: +300 to Armour",None,[("exact",300,"explicit.stat_1223912433")],False),
            ("en","20% increased Projectile Speed or +70 to maximum Life",None,[],True),
        )
        for realm,phrase,base,expected,confirmation in cases:
            result=matchers[realm].match(phrase)
            assert result["base"]==base and len(result["conditions"])==len(expected),(phrase,result)
            if confirmation is not None:
                assert result["needs_confirmation"]==confirmation,(phrase,result)
            for condition,(operator,value,stat_id) in zip(result["conditions"],expected,strict=True):
                assert (condition["operator"],condition["value"])==(operator,value),(phrase,result)
                assert stat_id in condition["official_ids"],(phrase,result)
            if phrase.startswith("-"):
                assert result["leftover"]==phrase,result
            if result["unresolved_groups"]:
                assert result["unresolved_groups"][0]["text"]==phrase,result
            samples.append({"realm":realm,"phrase":phrase,"result":result})

        tw=matchers["tw"].affixes
        for stat_id,base,min_sources in (
            ("explicit.stat_3299347043","Amethyst Ring",1),
            ("explicit.stat_3759663284",None,1),
            ("explicit.stat_3680664274",None,1),
        ):
            result=tw.describe(stat_id,base)
            assert {word["realm"] for word in result["official_wordings"]}=={"tw","en"}
            assert len(result["raw_pool_evidence"])>=min_sources
            sources.append({"official_id":stat_id,"base_en":base,"official_wordings":result["official_wordings"],
                            "pool_records":len(result["raw_pool_evidence"]),
                            "base_tier_source_candidates":len(result["tier_source_candidates"])})
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()
    return {"coverage":coverage,"cases":samples,"reverse_and_pool":sources}


if __name__=="__main__":
    print(json.dumps(verify(Path(sys.argv[1])),ensure_ascii=False,indent=2))
