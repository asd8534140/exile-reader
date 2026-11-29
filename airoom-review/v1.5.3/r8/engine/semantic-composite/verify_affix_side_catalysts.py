"""Distinguish prefix or suffix quality, affix counts, and crafting source."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def verify(database):
    prefix = "pseudo.pseudo_jewellery_prefix_quality"
    suffix = "pseudo.pseudo_jewellery_suffix_quality"
    cases = (
        ("tw", "紫晶戒指、左旋催化劑品質至少17%、已腐化、生命至少69",
         {prefix: 17, "pseudo.pseudo_total_life": 69}, "true"),
        ("en", "Onyx Amulet; dextral catalyst quality at least 19%; uncorrupted; dexterity at least 23",
         {suffix: 19, "pseudo.pseudo_total_dexterity": 23}, "false"),
        ("tw", "紫晶戒指、稀有裝備、右旋催化劑品質20%以上、空後綴至少1",
         {suffix: 20, "pseudo.pseudo_number_of_empty_suffix_mods": 1}, None),
        ("tw", "紫晶戒指、前綴催化品質至少17%、後綴催化品質至少13%", None, "互相衝突"),
        ("en", "Onyx Amulet; tainted catalyst quality at least 19%; corrupted", None, "待確認"),
        ("tw", "紫晶戒指、已腐化、由玷汙催化劑取得前綴催化品質至少18%", None, "待確認"),
        ("tw", "紫晶戒指、左旋催化劑品質21%以上", None, "1–20"),
    )
    matchers = {realm: CompositeMatcher(database, realm) for realm in ("tw", "en")}
    outputs = []
    try:
        for realm, phrase, stats, other in cases:
            result = preview(matchers[realm], phrase)
            assert result["phrase"] == phrase and not result["live_query"]
            draft = result["trade_json"]
            if stats is None:
                assert draft is None and any(other in r for r in result["reasons"]), result
            else:
                query = draft["query"]
                assert {s["id"]: s["value"] for s in query["stats"][0]["filters"]} == {
                    key: {"min": value} for key, value in stats.items()}
                if other:
                    assert query["filters"]["misc_filters"]["filters"]["corrupted"] == {"option": other}
            outputs.append({k: result[k] for k in ("realm", "phrase", "trade_json", "reasons", "live_query")})
        return outputs
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(verify(Path(sys.argv[1])), ensure_ascii=False, indent=2))
