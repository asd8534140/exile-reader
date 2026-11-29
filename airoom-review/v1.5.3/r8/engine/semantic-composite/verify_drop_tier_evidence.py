"""Verify drop-tier overlap leaves requested market filters intact."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def main(database):
    cases = (
        ("tw", "鋼鑄戒指、未鑑定階級T3以上、稀有裝備、物等82以上", {"min": 3}, (3, [3, 4, 5])),
        ("tw", "冥河腰帶、未鑑定階級T4、物等84以上", {"min": 4, "max": 4}, (5, [])),
        ("en", "Stygian Vise; unidentified item tier 5; magic item", {"min": 5, "max": 5}, (5, [5])),
        ("en", "Steel Ring; unidentified item tier 2; rare item", {"min": 2, "max": 2}, (3, [])),
        ("tw", "紫晶戒指、未鑑定階級T3", {"min": 3, "max": 3}, None),
        ("tw", "鋼鑄戒指、未鑑定階級T3以上、已鑑定", None, None),
    )
    matchers = {realm: CompositeMatcher(database, realm) for realm in ("tw", "en")}
    outputs = []
    try:
        for realm, phrase, bounds, expected in cases:
            result = preview(matchers[realm], phrase)
            assert result["phrase"] == phrase and not result["live_query"]
            draft = result["trade_json"]
            evidence = result["drop_tier_evidence"]
            if bounds is None:
                assert draft is None
            else:
                assert draft["query"]["filters"]["misc_filters"]["filters"]["unidentified_tier"] == bounds
            if expected is None:
                assert evidence is None
            else:
                assert (evidence["minimum"], evidence["overlapping_documented_tiers"]) == expected
                assert evidence["scope"] == "core_magic_and_rare_drops"
                assert evidence["requested_tier_bounds"] == bounds
            outputs.append({k: result[k] for k in (
                "realm", "phrase", "trade_json", "drop_tier_evidence", "reasons", "live_query",
            )})
        return outputs
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(main(Path(sys.argv[1])), ensure_ascii=False, indent=2))
