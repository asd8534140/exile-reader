"""Exercise 3.30 drop tier as a separate item-level property."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def main(database):
    cases = (
        ("tw", "釦釘手套、稀有裝備、未鑑定階級T4以上、物等85以上", {"min": 4}, "rare"),
        ("tw", "紫晶戒指、未鑑定階級T2、未腐化", {"min": 2, "max": 2}, None),
        ("en", "Spine Bow; magic item; unidentified item tier 5; fractured item", {"min": 5, "max": 5}, "magic"),
        ("en", "Astral Plate; rare item; unidentified tier less than 4; 6L", {"max": 3}, "rare"),
        ("tw", "紫晶戒指、未鑑定階級4、已鑑定", None, "互相衝突"),
        ("tw", "紫晶戒指、未鑑定階級5、生命80以上", None, "市場行為"),
        ("tw", "紫晶戒指、未鑑定階級6", None, "整數條件範圍"),
        ("tw", "紫晶戒指、未鑑定階級高於5", None, "沒有解"),
        ("tw", "紫晶戒指、生命T4", None, "待確認"),
        ("en", "Stormshroud; unidentified item tier 5", None, "基底或類別"),
    )
    matchers = {realm: CompositeMatcher(database, realm) for realm in ("tw", "en")}
    outputs = []
    try:
        for realm, phrase, wanted, rarity in cases:
            result = preview(matchers[realm], phrase)
            assert result["phrase"] == phrase and not result["live_query"]
            draft = result["trade_json"]
            if wanted is None:
                assert draft is None and any(rarity in r for r in result["reasons"]), result
            else:
                filters = draft["query"]["filters"]
                misc = filters["misc_filters"]["filters"]
                assert misc["unidentified_tier"] == wanted and misc["identified"] == {"option": "false"}
                if rarity:
                    assert filters["type_filters"]["filters"]["rarity"] == {"option": rarity}
                if "物等" in phrase:
                    assert misc["ilvl"] == {"min": 85}
                if "fractured item" in phrase:
                    assert misc["fractured_item"] == {"option": "true"}
                if "6L" in phrase:
                    assert filters["socket_filters"]["filters"]["links"] == {"min": 6}
            outputs.append({k: result[k] for k in ("realm", "phrase", "trade_json", "reasons", "live_query")})
        return outputs
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(main(Path(sys.argv[1])), ensure_ascii=False, indent=2))
