"""Verify item quality and independent defensive calculations."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def verify(database):
    cases = (
        ("tw", "瓦爾法衣、實際品質至少26%、最大品質能盾至少590、基礎百分比80%以上",
         {"misc_filters": {"quality": {"min": 26}},
          "armour_filters": {"es": {"min": 590}, "base_defence_percentile": {"min": 80}}}),
        ("en", "Spine Bow; item quality > 24%; pdps at least 415",
         {"misc_filters": {"quality": {"min": 25}}, "weapon_filters": {"pdps": {"min": 415}}}),
        ("tw", "弓、品質等於30%、未腐化",
         {"type_filters": {"category": {"option": "weapon.bow"}},
          "misc_filters": {"quality": {"min": 30, "max": 30}, "corrupted": {"option": "false"}}}),
        ("en", "Astral Plate; quality 19% or less",
         {"misc_filters": {"quality": {"max": 19}}}),
        ("tw", "瓦爾法衣、品質至少24%、品質21%以下", "互相衝突"),
        ("en", "Spine Bow; quality 23.5%", "整數條件範圍"),
        ("tw", "紫晶戒指、品質20%以上", "武器或防具"),
        ("tw", "瓦爾法衣、品質等於0%", "未顯示品質"),
        ("tw", "瓦爾法衣、目前能盾至少590、實際品質至少24%", "最大品質計算"),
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
            results.append({key: result[key] for key in ("phrase", "realm", "trade_json", "reasons", "live_query")})
        return results
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(verify(Path(sys.argv[1])), ensure_ascii=False, indent=2))
