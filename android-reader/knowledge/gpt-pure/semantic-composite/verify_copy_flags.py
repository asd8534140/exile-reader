"""Verify copy and split item flags, distinct from crafting eligibility."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def main(database):
    cases = (
        ("tw", "紫晶戒指、稀有裝備、已複製、已工藝、生命至少85",
         {"mirrored": "true", "crafted": "true"}),
        ("tw", "暮光法衣、已分化、未複製、六洞", {"split": "true", "mirrored": "false"}),
        ("en", "Spine Bow; not split; mirrored; pdps at least 680", {"split": "false", "mirrored": "true"}),
        ("tw", "紫晶戒指、已複製、未複製", "互相衝突"),
        ("tw", "胸甲、已分化、未分化、六洞", "互相衝突"),
        ("tw", "胸甲、未分化、可以分化", "待確認"),
        ("tw", "脊弓、可複製、物理每秒傷害850以上", "待確認"),
        ("tw", "胸甲、已複製、可以上工藝", "搜尋意圖"),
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
            else:
                query = draft["query"]
                filters = query["filters"]
                assert filters["misc_filters"]["filters"] == {
                    key: {"option": value} for key, value in expected.items()
                }
                if "六洞" in phrase:
                    assert filters["socket_filters"]["filters"]["sockets"] == {"min": 6, "max": 6}
                if realm == "en":
                    assert filters["weapon_filters"]["filters"]["pdps"] == {"min": 680}
                if "生命" in phrase:
                    assert query["stats"][0]["filters"][0]["value"] == {"min": 85}
            outputs.append({k: result[k] for k in ("realm", "phrase", "trade_json", "reasons", "live_query")})
        return outputs
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(main(Path(sys.argv[1])), ensure_ascii=False, indent=2))
