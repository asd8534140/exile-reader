"""Verify independent minimums for Strength, Dexterity and Intelligence."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def verify(database):
    cases = (
        ("tw", "紫晶戒指、力敏智各至少25、敏捷至少45、生命至少73",
         {"strength": 25, "dexterity": 45, "intelligence": 25, "life": 73}),
        ("en", "Astral Plate; each of the three attributes at least 17; required strength 200 or less",
         {"strength": 17, "dexterity": 17, "intelligence": 17}),
        ("tw", "胸甲、三項屬性各至少25、力量20以下", "互相衝突"),
        ("tw", "紫晶戒指、每項能力0以上", "缺少該項"),
        ("tw", "骸骨之戒、力敏智合計至少90", "待確認"),
        ("tw", "紫晶戒指、力敏智各至少25%", "單位"),
        ("en", "Amethyst Ring; each attribute at least 12.5", "整數"),
        ("en", "Amethyst Ring; each attribute at least 12 or strength at least 30", "選項"),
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
                if "合計" in phrase:
                    assert result["parsed"]["unresolved_groups"][0]["text"] == "力敏智合計至少90"
            else:
                query = draft["query"]
                assert {s["id"]: s["value"] for s in query["stats"][0]["filters"]} == {
                    f"pseudo.pseudo_total_{key}": {"min": value} for key, value in expected.items()
                }
                if realm == "en":
                    assert query["filters"]["req_filters"]["filters"]["str"] == {"max": 200}
            outputs.append({k: result[k] for k in ("realm", "phrase", "trade_json", "reasons", "live_query")})
        return outputs
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(verify(Path(sys.argv[1])), ensure_ascii=False, indent=2))
