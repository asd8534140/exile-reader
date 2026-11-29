"""Verify Synthesis item flags do not stand in for implicit source."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def main(database):
    cases = (
        ("tw", "紫晶戒指、追憶之物、未腐化、生命70以上", "true", "pseudo.pseudo_total_life"),
        ("en", "Spine Bow; non-synthesised item; fractured item; PDPS at least 445", "false", None),
        ("tw", "紫晶戒指、追憶物品、已腐化、抗性催化品質至少15%", "true",
         "pseudo.pseudo_jewellery_resistance_quality"),
        ("tw", "紫晶戒指、追憶之物、非追憶之物", None, "互相衝突"),
        ("tw", "紫晶戒指、追憶之物、破裂之物", None, "追憶與破裂"),
        ("en", "Amethyst Ring; synthesised item; fractured affix: +75 to maximum life", None, "追憶與破裂"),
        ("tw", "紫晶戒指、追憶之物、追憶固定詞綴：+13 全能力", None, "詞綴來源"),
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
                misc = query["filters"]["misc_filters"]["filters"]
                assert misc["synthesised_item"] == {"option": state}
                if expected:
                    assert expected in {x["id"] for x in query["stats"][0]["filters"]}
                else:
                    assert misc["fractured_item"] == {"option": "true"}
                    assert query["filters"]["weapon_filters"]["filters"]["pdps"] == {"min": 445}
            outputs.append({k: result[k] for k in ("realm", "phrase", "trade_json", "reasons", "live_query")})
        return outputs
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(main(Path(sys.argv[1])), ensure_ascii=False, indent=2))
