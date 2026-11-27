"""Verify signed trade bounds for two already evidenced mana-cost crafts."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def main(database):
    channelling = "crafted.stat_2421446548"
    non_channelling = "crafted.stat_677564538"
    cases = (
        ("tw", "紫晶戒指、工藝詞綴：非引導魔耗減少至少6、生命至少74", non_channelling, {"max": -6}),
        ("en", "Amulet; crafted affix reduce channelling mana cost by at most 2; item level at least 76",
         channelling, {"min": -2}),
        ("tw", "骸骨之戒、工藝詞綴：非引導施放技能 −7 總魔力消耗、未腐化",
         non_channelling, {"min": -7, "max": -7}),
        ("en", "Amethyst Ring; crafted affix Non-Channelling Skills have -6 to Total Mana Cost or more; life at least 64",
         non_channelling, {"min": -6}),
        ("tw", "戒指、工藝詞綴：引導魔耗減少2、工藝詞綴：非引導魔耗減少6", "互斥詞綴群", None),
        ("tw", "暮光法衣、工藝詞綴：非引導魔耗降低6", "戒指或項鍊範圍", None),
        ("tw", "戒指、工藝詞綴：魔耗減少至少6", "未驗證為可表達", None),
        ("tw", "戒指、工藝詞綴：非引導魔耗減少至少6以下", "模板待核對", None),
        ("tw", "戒指、工藝詞綴：非引導魔耗減少2%、未腐化", "模板待核對", None),
        ("tw", "戒指、工藝詞綴：非引導施放技能 +7 總魔力消耗", "單一來源 ID", None),
        ("en", "Amethyst Ring; uncrafted; crafted affix reduce channelling mana cost by 2", "互相衝突", None),
    )
    matchers = {realm: CompositeMatcher(database, realm) for realm in ("tw", "en")}
    outputs = []
    try:
        for realm, phrase, expected, bounds in cases:
            result = preview(matchers[realm], phrase)
            assert result["phrase"] == phrase and not result["live_query"], result
            draft = result["trade_json"]
            if bounds is None:
                assert draft is None and any(expected in reason for reason in result["reasons"]), result
                if expected == "未驗證為可表達":
                    assert {choice["id"] for choice in result["sourced_stats"][0]["choices"]} == {
                        channelling, non_channelling,
                    }
            else:
                assert draft is not None, result
                query = draft["query"]
                fields = {stat["id"]: stat["value"] for stat in query["stats"][0]["filters"]}
                assert fields[expected] == bounds
                assert len(result["sourced_stats"][0]["bench_recipes"]) == 3
                if "生命" in phrase:
                    assert fields["pseudo.pseudo_total_life"] == {"min": 74}
                if "item level" in phrase:
                    assert query["filters"]["misc_filters"]["filters"]["ilvl"] == {"min": 76}
            outputs.append({k: result[k] for k in (
                "realm", "phrase", "trade_json", "reasons", "sourced_stats", "live_query",
            )})
        return outputs
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(main(Path(sys.argv[1])), ensure_ascii=False, indent=2))
