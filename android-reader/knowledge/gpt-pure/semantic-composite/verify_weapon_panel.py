"""Verify weapon-panel search conditions against the locked catalog."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def verify(database):
    cases = (
        ("tw", "脊弓、物理每秒傷害 450 以上、每秒攻擊次數至少 1.67、未腐化",
         {"pdps": {"min": 450}, "aps": {"min": 1.67}}, None),
        ("en", "Spine Bow; elemental DPS at least 420; attacks per second 1.8 or less",
         {"edps": {"min": 420}, "aps": {"max": 1.8}}, None),
        ("tw", "弓、PDPS 420、攻速17%以上", {"pdps": {"min": 420}}, None),
        ("tw", "紫晶戒指、PDPS 300", None, "武器基底或類別"),
        ("tw", "脊弓、PDPS 300%", None, "待確認條件"),
        ("en", "Spine Bow; aps > 1.7", None, "嚴格比較"),
        ("tw", "脊弓、PDPS 至少 500、PDPS 400 以下", None, "互相衝突"),
        ("tw", "脊弓、物傷至少 118%", None, "待確認條件"),
    )
    results = []
    for realm, phrase, expected, rejection in cases:
        matcher = CompositeMatcher(database, realm)
        try:
            result = preview(matcher, phrase)
        finally:
            matcher.affixes.db.close()
        assert result["phrase"] == phrase and not result["live_query"]
        draft = result["trade_json"]
        if rejection:
            assert draft is None and any(rejection in reason for reason in result["reasons"]), result
        else:
            assert draft["query"]["filters"]["weapon_filters"]["filters"] == expected, result
            if phrase.endswith("未腐化"):
                assert draft["query"]["filters"]["misc_filters"]["filters"]["corrupted"] == {"option": "false"}
            if phrase.endswith("攻速17%以上"):
                assert draft["query"]["stats"][0]["filters"] == [
                    {"id": "explicit.stat_681332047", "value": {"min": 17}, "disabled": False}]
        results.append({key: result[key] for key in ("phrase", "realm", "trade_json", "reasons", "live_query")})
    return results


if __name__ == "__main__":
    print(json.dumps(verify(Path(sys.argv[1])), ensure_ascii=False, indent=2))
