#!/usr/bin/env python3
"""Check support scope, official category and preserved residual in both realms."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher


def verify(database):
    tw, en = (CompositeMatcher(database, realm) for realm in ("tw","en"))
    samples = {}
    try:
        def capture(matcher, phrase):
            result = matcher.match(phrase)
            samples[phrase] = result
            return result

        bow = capture(tw, "找自帶高階多重投射輔助、攻速21%以上、物理傷害210%以上的弓。")
        assert bow["item_categories"]==[{"id":"weapon.bow","text":"弓"}]
        assert not bow["leftover"] and bow["needs_confirmation"]
        assert [(c["concept"],c["operator"],c["value"]) for c in bow["conditions"]]==[
            ("attack_speed","min",21),("physical_damage_ambiguous","min",210)]
        assert not bow["conditions"][1]["official_ids"]
        support, = bow["socketed_supports"]
        assert support["requested_level"] is None
        assert [v["scope"] for v in support["source_candidates"]]==["imbued","socketed"]

        formal = capture(en, "Socketed gems are supported by level 18 Faster Projectiles Support on a Bow")
        support, = formal["socketed_supports"]
        assert support["level_operator"]=="exact" and support["requested_level"]==18
        assert [s["scope"] for s in support["source_candidates"]]==["socketed"]
        assert formal["item_categories"][0]["id"]=="weapon.bow" and formal["leftover"]==""

        imbued = capture(en, "imbued with Greater Volley Support on a Bow")
        support, = imbued["socketed_supports"]
        assert len(support["source_candidates"])==1
        assert support["source_candidates"][0]["catalog_level"]==1
        assert support["source_candidates"][0]["scope"]=="imbued"

        high = capture(tw, "自帶等級18的快速投射輔助、弓")
        support, = high["socketed_supports"]
        assert support["requested_level"]==18
        assert all(s["scope"]!="imbued" for s in support["source_candidates"])

        negative = capture(tw, "不需要自帶高階齊射輔助、弓")
        assert not negative["socketed_supports"] and negative["needs_confirmation"]
        assert negative["unresolved_groups"]==[{"text":"不需要自帶高階齊射輔助","reason":"exclusion_scope"}]
        group = capture(en, "Helmet or Gloves, built-in Faster Projectiles Support")
        assert not group["socketed_supports"] and not group["item_categories"]
        assert group["unresolved_groups"][0]["reason"]=="weighted_or_alternative_scope"

        unknown = capture(tw, "自帶宇宙火箭輔助的弓")
        assert not unknown["socketed_supports"] and "宇宙火箭" in unknown["leftover"]
        base = capture(tw, "紫晶戒指 生命79以上。")
        assert base["base"]=="紫晶戒指" and not base["item_categories"] and not base["needs_confirmation"]
        two = capture(tw, "弓、頭盔")
        assert len(two["item_categories"])==2 and two["needs_confirmation"]
        gem = capture(tw, "高階多重投射輔助")
        assert not gem["socketed_supports"] and gem["needs_confirmation"]
        mixed = capture(tw, "賦予等級1的冰風暴、自帶高階齊射輔助")
        assert mixed["granted_skills"] and mixed["socketed_supports"]

        conflict = capture(en, "built-in level 16 Faster Projectiles, built-in level 18 Faster Projectiles")
        assert conflict["needs_confirmation"] and len(conflict["socketed_supports"])==2
        assert "同一輔助又指定不同等級，請確認" in conflict["reasons"]

        inverse = tw.equipment.explain_support("explicit.indexable_support_1")
        assert inverse["related_scopes"]==["imbued","socketed"]
        assert "高階多重投射" in inverse["wording"]
        assert tw.equipment.explain_support("explicit.stat_681332047") is None
        return {"cases":len(samples),"samples":samples,"reverse":inverse,
                "catalog_support_names":{m.equipment.realm:len(m.equipment.supports) for m in (tw,en)}}
    finally:
        tw.affixes.db.close()
        en.affixes.db.close()


if __name__=="__main__":
    print(json.dumps(verify(Path(sys.argv[1])),ensure_ascii=False,indent=2))
