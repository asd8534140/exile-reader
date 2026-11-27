"""Verify that wear requirements, item level and granted stats remain distinct."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def verify(database):
    cases = (
        ("tw", "瓦爾法衣、需求等級72以下、智慧需求200以下、物等至少84、6連",
         {"req_filters": {"lvl": {"max": 72}, "int": {"max": 200}},
          "misc_filters": {"ilvl": {"min": 84}}, "socket_filters": {"links": {"min": 6}}}),
        ("en", "Spine Bow; dexterity requirement less than 220; item level at least 83; pdps at least 470",
         {"req_filters": {"dex": {"max": 219}}, "misc_filters": {"ilvl": {"min": 83}},
          "weapon_filters": {"pdps": {"min": 470}}}),
        ("tw", "紫晶戒指、需求力量不超過60、生命至少75",
         {"req_filters": {"str": {"max": 60}}}),
        ("tw", "胸甲、需求等級75以下、敏捷需求至少100、最大品質閃避1200以上",
         {"type_filters": {"category": {"option": "armour.chest"}},
          "req_filters": {"lvl": {"max": 75}, "dex": {"min": 100}},
          "armour_filters": {"ev": {"min": 1200}}}),
        ("tw", "胸甲、智慧需求等於0", "整數條件範圍"),
        ("en", "Vaal Regalia; intelligence requirement 194%", "待確認"),
        ("tw", "瓦爾法衣、需求等級至少80、需求等級75以下", "互相衝突"),
        ("tw", "瓦爾法衣、減少25%能力需求", "待確認"),
        ("tw", "弓、需求敏捷150以上、敏捷120以下", "未驗證為可表達"),
    )
    matchers = {realm: CompositeMatcher(database, realm) for realm in ("tw", "en")}
    results = []
    try:
        for realm, phrase, expected in cases:
            result = preview(matchers[realm], phrase)
            assert result["phrase"] == phrase and not result["live_query"]
            draft = result["trade_json"]
            if isinstance(expected, str):
                assert draft is None and any(expected in r for r in result["reasons"]), result
            else:
                assert {key: group["filters"] for key, group in draft["query"]["filters"].items()} == expected
                if "生命" in phrase:
                    assert draft["query"]["stats"][0]["filters"] == [
                        {"id": "pseudo.pseudo_total_life", "value": {"min": 75}, "disabled": False}]
            results.append({key: result[key] for key in ("phrase", "realm", "trade_json", "reasons", "live_query")})
        return results
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(verify(Path(sys.argv[1])), ensure_ascii=False, indent=2))
