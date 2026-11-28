"""Verify 3.30 partial lock crafts and preserve comparisons with ambiguous scope."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def main(database):
    cases = (
        ("tw", "紫晶戒指、稀有裝備、鎖一條前綴、生命至少81", "crafted.stat_181387736", 1),
        ("en", "Spine Bow; crafted affix 2 Suffix Modifiers cannot be changed; pdps at least 655",
         "crafted.stat_2390914662", 2),
        ("tw", "胸甲、2條後綴詞綴無法被變更、六洞", "crafted.stat_2390914662", 2),
        ("tw", "胸甲、鎖兩條後綴以上、六洞", "未驗證為可表達", None),
        ("tw", "胸甲、鎖一條前綴以下、六洞", "未驗證為可表達", None),
        ("tw", "紫晶戒指、未工藝、鎖一條後綴", "互相衝突", None),
        ("tw", "紫晶戒指、鎖前綴", "待確認", None),
        ("tw", "紫晶戒指、工藝詞綴：前綴無法被變更", "模板待核對", None),
        ("tw", "紫晶戒指、破裂詞綴：1條前綴詞綴無法被變更", "單一來源 ID", None),
        ("tw", "紫晶戒指、鎖三條前綴", "待確認", None),
        ("tw", "紫晶戒指、鎖一條前綴、鎖二條前綴", "互相衝突", None),
    )
    matchers = {realm: CompositeMatcher(database, realm) for realm in ("tw", "en")}
    try:
        outputs = []
        for realm, phrase, expected, count in cases:
            result = preview(matchers[realm], phrase)
            assert result["phrase"] == phrase and not result["live_query"], result
            draft = result["trade_json"]
            if count is None:
                assert draft is None and any(expected in reason for reason in result["reasons"]), result
                if expected == "未驗證為可表達":
                    choices = result["sourced_stats"][0]["choices"]
                    assert len(choices) == (3 if "以下" in phrase else 2), choices
            else:
                query = draft["query"]
                stats = {stat["id"]: stat["value"] for stat in query["stats"][0]["filters"]}
                assert stats[expected] == {"min": count, "max": count}, result
                if "生命" in phrase:
                    assert stats["pseudo.pseudo_total_life"] == {"min": 81}
                if realm == "en":
                    assert query["filters"]["weapon_filters"]["filters"]["pdps"] == {"min": 655}
                if "六洞" in phrase:
                    assert query["filters"]["socket_filters"]["filters"]["sockets"] == {"min": 6, "max": 6}
            outputs.append({k: result[k] for k in (
                "realm", "phrase", "sourced_stats", "trade_json", "reasons", "live_query"
            )})
        return outputs
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(main(Path(sys.argv[1])), ensure_ascii=False, indent=2))
