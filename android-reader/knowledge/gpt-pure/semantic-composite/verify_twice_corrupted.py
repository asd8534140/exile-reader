"""Verify the double corruption item flag and unresolved implicits."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def main(database):
    cases = (
        ("tw", "胸甲、六洞、六連、雙重腐化", "true", {"sockets": {"min": 6, "max": 6}, "links": {"min": 6}}),
        ("en", "Astral Plate; corrupted; not twice corrupted; 6-link", "false", {"links": {"min": 6}}),
        ("en", "Tabula Rasa; twice corrupted; 6 sockets", "true", {"sockets": {"min": 6, "max": 6}}),
        ("tw", "紫晶戒指、雙重腐化、未腐化", None, "與未腐化互相衝突"),
        ("tw", "紫晶戒指、雙重腐化、雙腐兩條固定詞綴", None, "待確認"),
        ("tw", "紫晶戒指、雙重腐化、未雙重腐化", None, "互相衝突"),
        ("tw", "胸甲、總插槽數最多五、六連、雙重腐化", None, "連線下限"),
    )
    matchers = {realm: CompositeMatcher(database, realm) for realm in ("tw", "en")}
    outputs = []
    try:
        for realm, phrase, flag, expected in cases:
            result = preview(matchers[realm], phrase)
            assert result["phrase"] == phrase and not result["live_query"]
            draft = result["trade_json"]
            if flag is None:
                assert draft is None and any(expected in r for r in result["reasons"]), result
            else:
                query = draft["query"]
                filters = query["filters"]
                misc = filters["misc_filters"]["filters"]
                assert misc["twice_corrupted"] == {"option": flag}
                assert filters["socket_filters"]["filters"] == expected
                if "Tabula Rasa" in phrase:
                    assert query["name"] == "Tabula Rasa" and query["type"] == "Simple Robe"
                if "Astral" in phrase:
                    assert misc["corrupted"] == {"option": "true"}
            outputs.append({k: result[k] for k in ("realm", "phrase", "trade_json", "reasons", "live_query")})
        return outputs
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(main(Path(sys.argv[1])), ensure_ascii=False, indent=2))
