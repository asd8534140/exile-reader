"""Verify equipment Ward and shield block as separate official panel fields."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def verify(database):
    cases = (
        ("tw", "盾、盾牌格擋至少27%、最大品質護甲至少500", {"block": {"min": 27}, "ar": {"min": 500}}),
        ("en", "Shield; shield block chance at most 36%; maximum quality energy shield at least 130",
         {"block": {"max": 36}, "es": {"min": 130}}),
        ("en", "Runic Gauntlets; maximum quality ward at least 190; life at least 65", {"ward": {"min": 190}}),
        ("tw", "頭盔、滿品質保護至少150、未腐化", {"ward": {"min": 150}}),
        ("tw", "胸甲、盾牌格擋至少27%", "可核對的盾牌類別"),
        ("tw", "鞋子、保護至少150", "是否依最大品質計算"),
        ("tw", "盾、法術格擋至少30%", "待確認"),
        ("en", "Shield; shield block chance at least 101%", "整數條件範圍"),
        ("en", "Runic Gauntlets; maximum quality ward > 150", "嚴格比較"),
        ("tw", "盾、盾牌格擋至少30%、盾牌格擋最多27%", "互相衝突"),
    )
    matchers = {realm: CompositeMatcher(database, realm) for realm in ("tw", "en")}
    try:
        evidence = []
        for realm, phrase, expected in cases:
            result = preview(matchers[realm], phrase)
            assert result["phrase"] == phrase and not result["live_query"]
            draft = result["trade_json"]
            if isinstance(expected, str):
                assert draft is None and any(expected in reason for reason in result["reasons"]), result
            else:
                assert draft and draft["query"]["filters"]["armour_filters"]["filters"] == expected, result
            evidence.append({k: result[k] for k in ("realm", "phrase", "item_bounds", "trade_json", "reasons", "live_query")})
        return evidence
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(verify(Path(sys.argv[1])), ensure_ascii=False, indent=2))
