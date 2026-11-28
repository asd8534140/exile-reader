"""Verify trade clause punctuation without losing names, values or alternatives."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def verify(database):
    cases = (
        ("tw", "暮光法衣，六洞，最大品質能盾至少1,200，未腐化", {
            "socket_filters": {"sockets": {"min": 6, "max": 6}},
            "armour_filters": {"es": {"min": 1200}}, "misc_filters": {"corrupted": {"option": "false"}},
        }),
        ("en", "Spine Bow, total DPS at least 1,150, weapon crit chance at least 8.1%, mirrored", {
            "weapon_filters": {"dps": {"min": 1150}, "crit": {"min": 8.1}},
            "misc_filters": {"mirrored": {"option": "true"}},
        }),
        ("en", "Jack, the Axe, uncorrupted, item level at least 74", {
            "misc_filters": {"ilvl": {"min": 74}, "corrupted": {"option": "false"}},
        }),
        ("tw", "脊弓，物理DPS至少1，200，未複製", {
            "weapon_filters": {"pdps": {"min": 1200}}, "misc_filters": {"mirrored": {"option": "false"}},
        }),
        ("tw", "鞋子，跑速至少30%，或手套，生命至少75", "選項條件"),
        ("en", "Spine Bow, total DPS at least 1,15, mirrored", "待確認"),
        ("en", "Spine Bow, total DPS at least 800, excluding mirrored", "排除"),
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
                assert {section: info["filters"] for section, info in draft["query"]["filters"].items()} == expected
                if phrase.startswith("Jack"):
                    assert draft["query"]["name"] == "Jack, the Axe"
            evidence.append({k: result[k] for k in ("realm", "phrase", "item_bounds", "trade_json", "reasons", "live_query")})
        return evidence
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(verify(Path(sys.argv[1])), ensure_ascii=False, indent=2))
