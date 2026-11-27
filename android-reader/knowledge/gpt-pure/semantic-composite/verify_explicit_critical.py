"""Verify scoped critical stats and keep weapon panel values separate."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def verify(database):
    cases = (
        ("tw", "脊弓、武器暴擊機率至少8.4%、顯性詞綴：武器區域暴擊率至少25%",
         {"explicit.stat_2375316951": 25}, ("weapon_filters", "crit", 8.4)),
        ("en", "Amulet, explicit affix global critical strike chance at least 28%, explicit affix global critical strike multiplier 24% or more",
         {"explicit.stat_587431675": 28, "explicit.stat_3556824919": 24}, None),
        ("tw", "盾、顯性詞綴：法術暴擊率至少58%、盾牌格擋至少25%",
         {"explicit.stat_737908626": 58}, ("armour_filters", "block", 25)),
        ("tw", "項鍊、顯性詞綴：武器區域暴擊率至少25%", "武器基底或類別", None),
        ("tw", "脊弓、暴擊至少8%、物理DPS380以上", "待確認", None),
        ("tw", "盾、顯性詞綴：攻擊暴擊率至少30%", "模板待核對", None),
        ("tw", "脊弓、武器暴擊機率至少7.5%、顯性詞綴：武器區域暴擊率至少23.5%", "模板待核對", None),
    )
    matchers = {realm: CompositeMatcher(database, realm) for realm in ("tw", "en")}
    try:
        evidence = []
        for realm, phrase, expected, panel in cases:
            result = preview(matchers[realm], phrase)
            assert result["phrase"] == phrase and not result["live_query"]
            draft = result["trade_json"]
            if isinstance(expected, str):
                assert draft is None and any(expected in reason for reason in result["reasons"]), result
            else:
                assert draft, result
                query = draft["query"]
                assert {entry["id"]: entry["value"] for entry in query["stats"][0]["filters"]} == {
                    key: {"min": value} for key, value in expected.items()
                }
                if panel:
                    section, field, value = panel
                    assert query["filters"][section]["filters"][field] == {"min": value}
            evidence.append({k: result[k] for k in (
                "realm", "phrase", "sourced_stats", "item_bounds", "trade_json", "generation_evidence", "reasons", "live_query",
            )})
        return evidence
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(verify(Path(sys.argv[1])), ensure_ascii=False, indent=2))
