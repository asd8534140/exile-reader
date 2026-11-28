"""Verify Eldritch side presence separately from the tier and implicit effect."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def main(database):
    cases = (
        ("tw", "暮光法衣、稀有裝備、灼烙總督物品、吞噬天地物品、最大品質能盾至少650",
         {"searing_item": "true", "tangled_item": "true"}),
        ("tw", "鞋子、吞噬天地物品、非灼烙總督物品、移動速度35%以上",
         {"tangled_item": "true", "searing_item": "false"}),
        ("en", "Spiked Gloves; Searing Exarch Item; not an Eater of Worlds Item; life at least 65",
         {"searing_item": "true", "tangled_item": "false"}),
        ("tw", "鞋子、吞噬天地物品、非吞噬天地物品", "互相衝突"),
        ("tw", "脊弓、灼烙總督物品、物理每秒傷害750以上", "胸甲、鞋子、手套或頭盔"),
        ("tw", "箭袋、吞噬天地物品、生命70以上", "胸甲、鞋子、手套或頭盔"),
        ("tw", "胸甲、灼烙總督物品、至少卓越階級", "待確認"),
        ("tw", "手套、吞噬天地物品、吞噬隱性火抗20%以上", "待確認"),
        ("tw", "胸甲、沒有異能勢力", "待確認"),
    )
    matchers = {realm: CompositeMatcher(database, realm) for realm in ("tw", "en")}
    try:
        outputs = []
        for realm, phrase, expected in cases:
            result = preview(matchers[realm], phrase)
            assert result["phrase"] == phrase and not result["live_query"], result
            draft = result["trade_json"]
            if isinstance(expected, str):
                assert draft is None and any(expected in reason for reason in result["reasons"]), result
            else:
                assert draft is not None, result
                query = draft["query"]
                filters = query["filters"]
                assert filters["misc_filters"]["filters"] == {
                    key: {"option": value} for key, value in expected.items()
                }
                if "能盾" in phrase:
                    assert filters["armour_filters"]["filters"]["es"] == {"min": 650}
                if "移動速度" in phrase:
                    assert query["stats"][0]["filters"][0]["value"] == {"min": 35}
                if realm == "en":
                    assert query["type"] == "Spiked Gloves"
                    assert query["stats"][0]["filters"][0]["value"] == {"min": 65}
            outputs.append({k: result[k] for k in (
                "realm", "phrase", "item_options", "trade_json", "reasons", "live_query"
            )})
        return outputs
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(main(Path(sys.argv[1])), ensure_ascii=False, indent=2))
