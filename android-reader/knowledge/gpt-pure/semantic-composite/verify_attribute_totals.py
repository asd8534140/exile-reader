"""Verify single-attribute totals alongside other trade conditions."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def verify(database):
    cases = (
        ("tw", "弓、需求敏捷200以下、敏捷至少25、PDPS至少360", {"dexterity": {"min": 25}},
         {"req_filters": {"dex": {"max": 200}}, "weapon_filters": {"pdps": {"min": 360}}}),
        ("tw", "紫晶戒指、力量至少45、智慧至少20、未腐化",
         {"strength": {"min": 45}, "intelligence": {"min": 20}}, {"misc_filters": {"corrupted": {"option": "false"}}}),
        ("en", "Astral Plate; required strength 200 or less; strength at least 30",
         {"strength": {"min": 30}}, {"req_filters": {"str": {"max": 200}}}),
        ("en", "Vaal Regalia; intelligence 40 or more; maximum-quality energy shield at least 500",
         {"intelligence": {"min": 40}}, {"armour_filters": {"es": {"min": 500}}}),
        ("tw", "紫晶戒指、力量40%以上", "單位", {}),
        ("tw", "紫晶戒指、全能力至少30", "未驗證為可表達", {}),
        ("en", "Amethyst Ring; strength at least 45; strength 30 or less", "互相衝突", {}),
        ("tw", "紫晶戒指、力量與敏捷合計100以上", "待確認", {}),
    )
    matchers = {realm: CompositeMatcher(database, realm) for realm in ("tw", "en")}
    results = []
    try:
        for realm, phrase, expected, expected_groups in cases:
            result = preview(matchers[realm], phrase)
            assert result["phrase"] == phrase and not result["live_query"]
            draft = result["trade_json"]
            if isinstance(expected, str):
                assert draft is None and any(expected in r for r in result["reasons"]), result
            else:
                stats = draft["query"]["stats"][0]["filters"]
                assert {s["id"]: s["value"] for s in stats} == {
                    f"pseudo.pseudo_total_{name}": values for name, values in expected.items()}
                for group, filters in expected_groups.items():
                    assert draft["query"]["filters"][group]["filters"] == filters
            results.append({key: result[key] for key in ("phrase", "realm", "trade_json", "reasons", "live_query")})
        return results
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(verify(Path(sys.argv[1])), ensure_ascii=False, indent=2))
