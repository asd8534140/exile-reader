"""Verify unique whitespace partitions for base-led, whole panel lists."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def verify(database):
    cases = (
        ("tw", "脊弓 物理DPS480以上 武器暴擊機率至少7.8%", ("pdps", "crit")),
        ("en", "Spine Bow physical dps at least 480 weapon crit chance at least 7.8%", ("pdps", "crit")),
        ("tw", "暮光法衣 四洞 全白洞 滿品質能盾至少620", ("sockets", "sockets", "es")),
        ("tw", "盾 盾牌格擋至少27% 最大品質能盾至少160", ("block", "es")),
        ("en", "Vaal Regalia 5 sockets 6L", "連線下限"),
        ("tw", "脊弓 物理DPS480以上 或 元素DPS550以上", "選項條件"),
        ("en", "Spine Bow not total dps at least 850", "排除"),
        ("tw", "脊弓 物理DPS480以上 攻速提高20%以上", "待確認"),
    )
    matchers = {realm: CompositeMatcher(database, realm) for realm in ("tw", "en")}
    try:
        evidence = []
        for realm, phrase, expected in cases:
            result = preview(matchers[realm], phrase)
            assert result["phrase"] == phrase and not result["live_query"]
            if isinstance(expected, str):
                assert result["trade_json"] is None
                assert any(expected in reason for reason in result["reasons"]), result
            else:
                assert result["trade_json"] and tuple(x["field"] for x in result["item_bounds"]) == expected, result
            evidence.append({k: result[k] for k in ("realm", "phrase", "item_bounds", "trade_json", "reasons", "live_query")})
        return evidence
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(verify(Path(sys.argv[1])), ensure_ascii=False, indent=2))
