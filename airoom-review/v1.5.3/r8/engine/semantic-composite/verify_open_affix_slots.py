"""Verify rare equipment's separate prefix and suffix vacancies."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def verify(database):
    cases = (
        ("tw", "紫晶戒指、稀有裝備、空一前、混抗至少20%、未腐化", "prefix", 1),
        ("en", "Spine Bow; rare item; open suffix; PDPS at least 440", "suffix", 1),
        ("tw", "胸甲、稀有物品、空後綴至少2、最大品質閃避900以上", "suffix", 2),
        ("tw", "紫晶戒指、空一前", "prefix", 1),
        ("tw", "紫晶戒指、稀有裝備、空前綴至少4", None, "1–3"),
        ("tw", "紫晶戒指、稀有裝備、空後綴等於0", None, "零空位"),
        ("tw", "紫晶戒指、稀有裝備、空一前、能上工藝", None, "搜尋意圖"),
        ("tw", "翠綠珠寶、稀有物品、空一後", None, "武器、防具或飾品"),
    )
    matchers = {realm: CompositeMatcher(database, realm) for realm in ("tw", "en")}
    results = []
    try:
        for realm, phrase, side, expected in cases:
            result = preview(matchers[realm], phrase)
            assert result["phrase"] == phrase and not result["live_query"]
            draft = result["trade_json"]
            if side:
                query = draft["query"]
                type_filters = query["filters"].get("type_filters", {}).get("filters", {})
                if "稀有" in phrase or "rare item" in phrase:
                    assert type_filters["rarity"] == {"option": "rare"}
                else:
                    assert "rarity" not in type_filters
                stats = {s["id"]: s["value"] for s in query["stats"][0]["filters"]}
                assert stats[f"pseudo.pseudo_number_of_empty_{side}_mods"] == {"min": expected}
                if "混抗" in phrase:
                    assert stats["pseudo.pseudo_total_chaos_resistance"] == {"min": 20}
                    assert query["filters"]["misc_filters"]["filters"]["corrupted"] == {"option": "false"}
                if "PDPS" in phrase:
                    assert query["filters"]["weapon_filters"]["filters"]["pdps"] == {"min": 440}
                if "閃避" in phrase:
                    assert query["filters"]["armour_filters"]["filters"]["ev"] == {"min": 900}
            else:
                assert draft is None and any(expected in reason for reason in result["reasons"]), result
            results.append({key: result[key] for key in ("phrase", "realm", "trade_json", "reasons", "live_query")})
        return results
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(verify(Path(sys.argv[1])), ensure_ascii=False, indent=2))
