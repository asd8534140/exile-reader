"""Verify item craft status composes independently of source-specific affixes."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def main(database):
    cases = (
        ("tw", "紫晶戒指、稀有裝備、未工藝、空後綴至少1、混抗20%以上", "false",
         {"pseudo.pseudo_number_of_empty_suffix_mods": 1, "pseudo.pseudo_total_chaos_resistance": 20}),
        ("en", "Spine Bow; crafted; crafted affix: 12% increased attack speed; item level at least 82", "true",
         {"crafted.stat_681332047": 12}),
        ("tw", "紫晶戒指、已工藝、未工藝", None, "互相衝突"),
        ("tw", "紫晶戒指、未工藝、工藝詞綴：+55 最大生命以上", None, "指定工藝詞綴"),
        ("tw", "紫晶戒指、未鑑定、未工藝", None, "市場行為"),
        ("tw", "紫晶戒指、未工藝、能上工藝", None, "搜尋意圖"),
    )
    matchers = {realm: CompositeMatcher(database, realm) for realm in ("tw", "en")}
    outputs = []
    try:
        for realm, phrase, state, expected in cases:
            result = preview(matchers[realm], phrase)
            assert result["phrase"] == phrase and not result["live_query"]
            draft = result["trade_json"]
            if state is None:
                assert draft is None and any(expected in r for r in result["reasons"]), result
            else:
                query = draft["query"]
                assert query["filters"]["misc_filters"]["filters"]["crafted"] == {"option": state}
                stats = {s["id"]: s["value"] for s in query["stats"][0]["filters"]}
                for key, value in expected.items():
                    assert stats[key]["min"] == value
                if realm == "en":
                    assert stats["crafted.stat_681332047"]["max"] == 12
                    assert query["filters"]["misc_filters"]["filters"]["ilvl"] == {"min": 82}
            outputs.append({k: result[k] for k in ("realm", "phrase", "trade_json", "reasons", "live_query")})
        return outputs
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(main(Path(sys.argv[1])), ensure_ascii=False, indent=2))
