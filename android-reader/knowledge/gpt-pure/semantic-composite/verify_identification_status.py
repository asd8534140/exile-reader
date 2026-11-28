"""Verify identification flags with visible filters and guard unknown combinations."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def main(database):
    cases = (
        ("tw", "紫晶戒指、稀有裝備、未鑑定、物等80以上、未腐化", "false",
         {"misc_filters": {"ilvl": {"min": 80}, "corrupted": {"option": "false"}}}),
        ("en", "Astral Plate; rare item; unidentified; ilvl at least 86; 6L", "false",
         {"misc_filters": {"ilvl": {"min": 86}}, "socket_filters": {"links": {"min": 6}}}),
        ("tw", "脊弓、已鑑定、物理每秒傷害420以上", "true",
         {"weapon_filters": {"pdps": {"min": 420}}}),
        ("tw", "胸甲、未鑑定、最大品質能盾至少600", None, "市場行為"),
        ("tw", "紫晶戒指、已鑑定、未鑑定、物等80以上", None, "互相衝突"),
        ("tw", "紫晶戒指、未鑑定、生命70以上", None, "市場行為"),
        ("en", "Stormshroud; unidentified", None, "市場行為"),
    )
    matchers = {realm: CompositeMatcher(database, realm) for realm in ("tw", "en")}
    outputs = []
    try:
        for realm, phrase, state, additional in cases:
            result = preview(matchers[realm], phrase)
            assert result["phrase"] == phrase and not result["live_query"]
            draft = result["trade_json"]
            if state is None:
                assert draft is None and any(additional in r for r in result["reasons"]), result
            else:
                groups = draft["query"]["filters"]
                assert groups["misc_filters"]["filters"]["identified"] == {"option": state}
                for group, filters in additional.items():
                    for key, value in filters.items():
                        assert groups[group]["filters"][key] == value
            outputs.append({k: result[k] for k in ("realm", "phrase", "trade_json", "reasons", "live_query")})
        return outputs
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(main(Path(sys.argv[1])), ensure_ascii=False, indent=2))
