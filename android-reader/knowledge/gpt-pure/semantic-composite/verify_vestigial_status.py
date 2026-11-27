"""Verify the Vestigial flag without substituting a unique modifier."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def verify(database):
    cases = (
        ("tw", "薛朗的護身長袍、殘存、五連、物等78以上", "薛朗的護身長袍", "true"),
        ("en", "Scold's Bridle; Vestigial; maximum quality energy shield at least 75", "Scold's Bridle", "true"),
        ("tw", "禁語、非殘存、未腐化", "禁語", "false"),
        ("tw", "禁語、殘存、非殘存", "互相衝突", None),
        ("tw", "頭盔、殘存、物等78以上", "正式傳奇名稱", None),
        ("tw", "薛朗的護身長袍、穢生、殘存", "版本關係待確認", None),
        ("tw", "薛朗的護身長袍、殘存、混沌傷害至少80%不穿透能盾", "待確認", None),
    )
    matchers = {realm: CompositeMatcher(database, realm) for realm in ("tw", "en")}
    try:
        evidence = []
        for realm, phrase, expected, flag in cases:
            result = preview(matchers[realm], phrase)
            assert result["phrase"] == phrase and not result["live_query"]
            draft = result["trade_json"]
            if flag is None:
                assert draft is None and any(expected in reason for reason in result["reasons"]), result
            else:
                assert draft, result
                query = draft["query"]
                assert query["name"] == expected
                assert query["filters"]["misc_filters"]["filters"]["vestigial"] == {"option": flag}
                assert query["stats"] == [{"type": "and", "filters": []}]
                if "五連" in phrase:
                    assert query["filters"]["socket_filters"]["filters"]["links"] == {"min": 5}
            evidence.append({k: result[k] for k in ("realm", "phrase", "item_options", "trade_json", "reasons", "live_query")})
        return evidence
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(verify(Path(sys.argv[1])), ensure_ascii=False, indent=2))
