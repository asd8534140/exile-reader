"""Verify explicit multiplier scope, not increased damage or character totals."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def verify(database):
    cases = (
        ("tw", "柴斧、顯性詞綴：物理持續傷害加成至少18%、顯性詞綴：通用持續傷害加成12%以上、物等80以上",
         {"explicit.stat_1314617696": 18, "explicit.stat_3988349707": 12}),
        ("en", "Spine Bow; explicit affix chaos dot multiplier at least 20%; explicit affix +12% to Cold Damage over Time Multiplier or more; pdps at least 340",
         {"explicit.stat_4055307827": 20, "explicit.stat_1950806024": 12}),
        ("tw", "項鍊、顯性詞綴：+19% 火焰持續傷害加成以上、生命55以上",
         {"explicit.stat_3382807662": 19, "pseudo.pseudo_total_life": 55}),
        ("tw", "戒指、顯性詞綴：火焰持續傷害加成至多20%", "僅設上限"),
        ("tw", "項鍊、顯性詞綴：非異常狀態的混沌持續傷害加成至少18%", "待核對"),
        ("tw", "項鍊、顯性詞綴：混沌持續傷害加成至少1.5%", "待核對"),
        ("en", "Spine Bow; fractured affix +15% to Cold Damage over Time Multiplier", "單一來源 ID"),
        ("tw", "項鍊、顯性詞綴：火焰持續傷害加成至少18%以下", "待核對"),
        ("en", "Spine Bow; explicit affix 18% increased Damage over Time", "單一來源 ID"),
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
                assert draft, result
                filters = draft["query"]["stats"][0]["filters"]
                assert {entry["id"]: entry["value"] for entry in filters} == {
                    key: {"min": value} for key, value in expected.items()
                }, result
            evidence.append({k: result[k] for k in (
                "realm", "phrase", "sourced_stats", "trade_json", "generation_evidence", "reasons", "live_query"
            )})
        return evidence
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(verify(Path(sys.argv[1])), ensure_ascii=False, indent=2))
