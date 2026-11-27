"""Verify separately scoped minion explicit stats and player stats."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def verify(database):
    cases = (
        ("tw", "骸骨之戒、顯性詞綴：召喚物傷害至少21%、顯性詞綴：召喚物最大生命18%以上、生命72以上",
         {"explicit.stat_1589917703": {"min": 21}, "explicit.stat_770672621": {"min": 18},
          "pseudo.pseudo_total_life": {"min": 72}}),
        ("en", "Bone Ring, explicit affix minion attack and cast speed at least 10%, explicit affix minion all elemental resistances 16% or more, life at least 56",
         {"explicit.stat_3091578504": {"min": 10}, "explicit.stat_1423639565": {"min": 16},
          "pseudo.pseudo_total_life": {"min": 56}}),
        ("tw", "骸骨之戒、顯性詞綴：召喚物攻擊速度至少9%、顯性詞綴：召喚物施放速度至少11%",
         {"explicit.stat_3375935924": {"min": 9}, "explicit.stat_4000101551": {"min": 11}}),
        ("tw", "骸骨之戒、顯性詞綴：召喚物速度至少15%", "模板待核對"),
        ("tw", "骸骨之戒、顯性詞綴：召喚物最大生命最多18%", "僅設上限"),
        ("en", "Bone Ring, explicit affix Minions have 18% increased maximum Life, life at least 70",
         {"explicit.stat_770672621": {"min": 18, "max": 18}, "pseudo.pseudo_total_life": {"min": 70}}),
        ("tw", "骸骨之戒、工藝詞綴：召喚物增加 12% 最大生命", "單一來源 ID"),
        ("tw", "骸骨之戒、顯性詞綴：召喚物全部元素抗性至少9", "模板待核對"),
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
                assert {entry["id"]: entry["value"] for entry in filters} == expected, result
            evidence.append({k: result[k] for k in (
                "realm", "phrase", "sourced_stats", "trade_json", "generation_evidence", "reasons", "live_query"
            )})
        return evidence
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(verify(Path(sys.argv[1])), ensure_ascii=False, indent=2))
