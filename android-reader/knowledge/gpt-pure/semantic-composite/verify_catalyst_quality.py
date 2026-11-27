"""Verify typed jewellery quality without changing the requested affix totals."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def verify(database):
    attribute = "pseudo.pseudo_jewellery_attribute_quality"
    resistance = "pseudo.pseudo_jewellery_resistance_quality"
    cases = (
        ("tw", "紫晶戒指、本質的催化劑品質至少18%、智慧至少31、未腐化",
         {attribute: 18, "pseudo.pseudo_total_intelligence": 31}, "corrupted"),
        ("tw", "戒指、抗性催化品質20%以上、混抗至少24%",
         {resistance: 20, "pseudo.pseudo_total_chaos_resistance": 24}, "category"),
        ("en", "Heavy Belt; prismatic catalyst quality at least 15%; required strength 70 or less",
         {resistance: 15}, "str"),
        ("tw", "紫晶戒指、能力值催化品質至少15%、抗性催化品質至少12%", None, "兩種"),
        ("tw", "紫晶戒指、抗性催化品質21%以上", None, "1–20"),
        ("tw", "脊弓、能力值催化品質20%以上", None, "戒指、項鍊或腰帶"),
        ("en", "Thief's Trinket; intrinsic catalyst quality at least 15%", None, "戒指、項鍊或腰帶"),
        ("tw", "紫晶戒指、抗性催化品質18.5%以上", None, "正整數"),
        ("tw", "紫晶戒指、品質20%以上", None, "武器或防具"),
    )
    other_filters = {
        "corrupted": ("misc_filters", {"option": "false"}),
        "category": ("type_filters", {"option": "accessory.ring"}),
        "str": ("req_filters", {"max": 70}),
    }
    matchers = {realm: CompositeMatcher(database, realm) for realm in ("tw", "en")}
    outputs = []
    try:
        for realm, phrase, stats, kind in cases:
            result = preview(matchers[realm], phrase)
            assert result["phrase"] == phrase and not result["live_query"]
            draft = result["trade_json"]
            if stats is None:
                assert draft is None and any(kind in r for r in result["reasons"]), result
            else:
                query = draft["query"]
                assert {s["id"]: s["value"] for s in query["stats"][0]["filters"]} == {
                    key: {"min": value} for key, value in stats.items()
                }
                group, expected = other_filters[kind]
                assert query["filters"][group]["filters"][kind] == expected
            outputs.append({k: result[k] for k in ("realm", "phrase", "trade_json", "reasons", "live_query")})
        return outputs
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(verify(Path(sys.argv[1])), ensure_ascii=False, indent=2))
