"""Verify influence candidates remain separate from effect sources and Eldritch flags."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def verify(database):
    cases = (
        ("tw", "骸骨之戒、救贖者底材、有狩獵者勢力、生命至少60", ["redeemer", "hunter"], False),
        ("en", "Spine Bow, Has Shaper Influence, Has Elder Influence, physical dps at least 500",
         ["shaper", "elder"], False),
        ("tw", "鞋子、有聖戰軍王勢力、跑速至少30%", ["crusader"], False),
        ("tw", "鞋子、有總督軍勢力、未腐化", ["warlord"], False),
        ("en", "Spine Bow, not Has Shaper Influence, physical dps at least 500", [], False),
        ("tw", "鞋子、有吞噬天地勢力、跑速至少30%", [], False),
        ("tw", "頭盔、吞噬天地物品、最大品質能盾至少130", [], True),
    )
    matchers = {realm: CompositeMatcher(database, realm) for realm in ("tw", "en")}
    try:
        evidence = []
        for realm, phrase, expected, complete in cases:
            result = preview(matchers[realm], phrase)
            assert result["phrase"] == phrase and not result["live_query"]
            assert (result["trade_json"] is not None) == complete, result
            states = result["influence_candidates"]
            assert [state["official_id"] for state in states] == [
                f"pseudo.pseudo_has_{influence}_influence" for influence in expected
            ]
            assert all(state["trade_encoding"] == "unverified" and state["term"] in phrase for state in states)
            if "底材" in phrase:
                assert [state["match"] for state in states] == ["legacy_alias_candidate", "official_wording"]
            if complete:
                assert result["trade_json"]["query"]["filters"]["misc_filters"]["filters"]["tangled_item"] == {
                    "option": "true"
                }
            evidence.append({k: result[k] for k in (
                "realm", "phrase", "influence_candidates", "trade_json", "reasons", "live_query",
            )})
        return evidence
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(verify(Path(sys.argv[1])), ensure_ascii=False, indent=2))
