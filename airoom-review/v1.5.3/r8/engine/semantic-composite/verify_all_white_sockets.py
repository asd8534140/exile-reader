"""Verify that all-white sockets are tied to exact total counts, not link counts."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def verify(database):
    cases = (
        ("tw", "暮光法衣、六洞、全白洞、5連", 6, 5),
        ("en", "Tabula Rasa, 6 sockets, all sockets are white, 6L", 6, 6),
        ("tw", "鞋子、四洞、全部插槽都是白色、跑速至少25%", 4, None),
        ("tw", "胸甲、全白洞、六連", "確切總插槽數", None),
        ("tw", "胸甲、總插槽至少五、全白洞", "確切總插槽數", None),
        ("tw", "胸甲、四洞、全白洞、六連", "連線下限超過總插槽上限", None),
        ("tw", "胸甲、四洞、全白洞、兩紅兩白", "待確認", None),
        ("tw", "胸甲、六白洞", "待確認", None),
        ("tw", "全白洞、四洞", "基底或類別", None),
    )
    matchers = {realm: CompositeMatcher(database, realm) for realm in ("tw", "en")}
    try:
        evidence = []
        for realm, phrase, expected, links in cases:
            result = preview(matchers[realm], phrase)
            assert result["phrase"] == phrase and not result["live_query"]
            draft = result["trade_json"]
            if isinstance(expected, str):
                assert draft is None and any(expected in reason for reason in result["reasons"]), result
            else:
                assert draft, result
                fields = draft["query"]["filters"]["socket_filters"]["filters"]
                assert fields["sockets"] == {"min": expected, "max": expected, "w": expected}
                assert fields.get("links") == ({"min": links} if links is not None else None)
            evidence.append({k: result[k] for k in ("realm", "phrase", "item_bounds", "trade_json", "reasons", "live_query")})
        return evidence
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(verify(Path(sys.argv[1])), ensure_ascii=False, indent=2))
