"""Verify weapon panel crit and total DPS in independent bilingual combinations."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def verify(database):
    cases = (
        ("tw", "脊弓、武器暴擊機率至少8.5%、總DPS850以上、物理DPS520以上",
         {"crit": {"min": 8.5}, "dps": {"min": 850}, "pdps": {"min": 520}}),
        ("en", "Spine Bow; total dps at least 850; weapon critical strike chance at most 9.25%; elemental dps at least 110",
         {"crit": {"max": 9.25}, "dps": {"min": 850}, "edps": {"min": 110}}),
        ("tw", "胸甲、武器暴擊機率9%以上、生命70以上", "武器基底或類別"),
        ("tw", "脊弓、總DPS600%以上", "待確認"),
        ("tw", "脊弓、角色暴擊機率60%以上、物理DPS400以上", "待確認"),
        ("en", "Spine Bow; weapon crit chance > 9.5%", "嚴格比較"),
        ("tw", "脊弓、武器暴擊機率101%以上", "待確認"),
        ("en", "Spine Bow; total dps at least 700; total dps at most 650", "上下限互相衝突"),
    )
    matchers = {realm: CompositeMatcher(database, realm) for realm in ("tw", "en")}
    try:
        evidence = []
        for realm, phrase, expected in cases:
            result = preview(matchers[realm], phrase)
            assert result["phrase"] == phrase and result["live_query"] is False
            draft = result["trade_json"]
            if isinstance(expected, str):
                assert draft is None and any(expected in reason for reason in result["reasons"]), result
            else:
                assert draft and draft["query"]["filters"]["weapon_filters"]["filters"] == expected, result
                assert draft["query"]["stats"] == [{"type": "and", "filters": []}], result
            evidence.append({k: result[k] for k in ("realm", "phrase", "item_bounds", "trade_json", "reasons", "live_query")})
        return evidence
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(verify(Path(sys.argv[1])), ensure_ascii=False, indent=2))
