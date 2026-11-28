"""Exercise defences with the same maximum-quality basis as trade."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def verify(database):
    cases = (
        ("tw", "瓦爾法衣、最大品質能盾至少600、未腐化、6連",
         {"armour_filters": {"es": {"min": 600}},
          "misc_filters": {"corrupted": {"option": "false"}}, "socket_filters": {"links": {"min": 6}}}),
        ("en", "Astral Plate; maximum-quality armour at least 1800; item level at least 84",
         {"armour_filters": {"ar": {"min": 1800}}, "misc_filters": {"ilvl": {"min": 84}}}),
        ("tw", "胸甲、滿品質閃避800以上、最大品質能盾至少250",
         {"armour_filters": {"ev": {"min": 800}, "es": {"min": 250}},
          "type_filters": {"category": {"option": "armour.chest"}}}),
        ("en", "Vaal Regalia; max-quality energy shield 700 or less",
         {"armour_filters": {"es": {"max": 700}}}),
        ("tw", "瓦爾法衣、目前能盾600以上", "最大品質計算"),
        ("tw", "瓦爾法衣、能盾600以上", "最大品質計算"),
        ("tw", "紫晶戒指、滿品質能盾300以上", "防具基底或類別"),
        ("tw", "瓦爾法衣、滿品質能盾600%、6連", "待確認"),
        ("en", "Vaal Regalia; max-quality energy shield > 600", "嚴格比較"),
        ("tw", "瓦爾法衣、滿品質能盾至少600、最大品質能盾500以下", "互相衝突"),
    )
    matchers = {realm: CompositeMatcher(database, realm) for realm in ("tw", "en")}
    results = []
    try:
        for realm, phrase, expected in cases:
            result = preview(matchers[realm], phrase)
            assert result["phrase"] == phrase and not result["live_query"]
            draft = result["trade_json"]
            if isinstance(expected, str):
                assert draft is None and any(expected in reason for reason in result["reasons"]), result
            else:
                assert {key: group["filters"] for key, group in draft["query"]["filters"].items()} == expected
            results.append({key: result[key] for key in (
                "phrase", "realm", "trade_json", "reasons", "live_query")})
        return results
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(verify(Path(sys.argv[1])), ensure_ascii=False, indent=2))
