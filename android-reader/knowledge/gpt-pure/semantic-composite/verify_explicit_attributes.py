"""Verify the selected source of the shared attribute modifier."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def verify(database):
    cases = (
        ("tw", "紫晶戒指、顯性詞綴：+13 全能力以上、未腐化、力敏智各至少20", {"min": 13}),
        ("en", "Onyx Amulet; explicit affix: +21 to all attributes; required level 80 or less",
         {"min": 21, "max": 21}),
        ("tw", "紫晶戒指、+13 全能力以上", "多種官方來源"),
        ("tw", "紫晶戒指、工藝詞綴：+13 全能力", "單一來源 ID"),
        ("tw", "紫晶戒指、顯性詞綴：+12.5 全能力", "正整數"),
        ("tw", "紫晶戒指、顯性詞綴：+21 力量", "單一來源 ID"),
        ("en", "Onyx Amulet; explicit affix: +24 to all attributes or more; explicit affix: +21 to all attributes",
         "互相衝突"),
    )
    matchers = {realm: CompositeMatcher(database, realm) for realm in ("tw", "en")}
    outputs = []
    try:
        for realm, phrase, expected in cases:
            result = preview(matchers[realm], phrase)
            assert result["phrase"] == phrase and not result["live_query"]
            draft = result["trade_json"]
            if isinstance(expected, str):
                assert draft is None and any(expected in r for r in result["reasons"]), result
            else:
                query = draft["query"]
                stats = {s["id"]: s["value"] for s in query["stats"][0]["filters"]}
                assert stats["explicit.stat_1379411836"] == expected
                assert result["sourced_stats"][0]["source"] == "explicit"
                if realm == "tw":
                    for stat in ("strength", "dexterity", "intelligence"):
                        assert stats[f"pseudo.pseudo_total_{stat}"] == {"min": 20}
                else:
                    assert query["filters"]["req_filters"]["filters"]["lvl"] == {"max": 80}
            outputs.append({k: result[k] for k in (
                "realm", "phrase", "trade_json", "sourced_stats", "generation_evidence", "reasons", "live_query",
            )})
        pool = [dict(row) for row in matchers["en"].affixes.db.execute(
            "SELECT id,item_level,side,spawn_tags,spawn_weights,ranges FROM affix_pool "
            "WHERE source='ModExplicit' AND id GLOB 'AllAttributes[1-8]' ORDER BY item_level"
        )]
        assert len(pool) == 8 and all(row["side"] == "Suffix" for row in pool)
        return {"cases": outputs, "raw_generation_pool": pool}
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(verify(Path(sys.argv[1])), ensure_ascii=False, indent=2))
