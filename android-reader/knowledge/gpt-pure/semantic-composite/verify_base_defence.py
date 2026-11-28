"""Check base roll percentile independently from finished defences."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def verify(database):
    cases = (
        ("tw", "瓦爾法衣、基礎防禦百分位至少90%、最大品質能盾至少580",
         {"armour_filters": {"base_defence_percentile": {"min": 90}, "es": {"min": 580}}}),
        ("en", "Astral Plate; base percentile 87.5 or more; ilvl at least 84",
         {"armour_filters": {"base_defence_percentile": {"min": 87.5}}, "misc_filters": {"ilvl": {"min": 84}}}),
        ("tw", "胸甲、基礎防禦平均百分位95%以上、滿品質閃避800以上",
         {"type_filters": {"category": {"option": "armour.chest"}},
          "armour_filters": {"base_defence_percentile": {"min": 95}, "ev": {"min": 800}}}),
        ("en", "Vaal Regalia; base percentile 0 or less",
         {"armour_filters": {"base_defence_percentile": {"max": 0}}}),
        ("tw", "胸甲、基礎護甲百分位90%以上", "基礎護甲百分位90%以上", "待確認"),
        ("tw", "紫晶戒指、基礎百分比91%以上", None, "防具基底或類別"),
        ("en", "Vaal Regalia; base percentile > 95", None, "嚴格比較"),
        ("tw", "胸甲、基礎百分比101%以上", None, "0–100"),
        ("tw", "胸甲、基礎百分比90%以上、基礎百分比85%以下", None, "互相衝突"),
    )
    matchers = {realm: CompositeMatcher(database, realm) for realm in ("tw", "en")}
    results = []
    try:
        for realm, phrase, expected, *rejection in cases:
            result = preview(matchers[realm], phrase)
            assert result["phrase"] == phrase and not result["live_query"]
            draft = result["trade_json"]
            if rejection:
                assert draft is None and any(rejection[0] in r for r in result["reasons"]), result
                if expected:
                    assert expected in result["parsed"]["leftover"], result
            else:
                assert {key: group["filters"] for key, group in draft["query"]["filters"].items()} == expected
            results.append({key: result[key] for key in ("phrase", "realm", "trade_json", "reasons", "live_query")})
        return results
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(verify(Path(sys.argv[1])), ensure_ascii=False, indent=2))
