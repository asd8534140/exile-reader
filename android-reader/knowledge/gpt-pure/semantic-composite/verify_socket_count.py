"""Verify socket-count and link-group constraints stay independent."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def main(database):
    cases = (
        ("tw", "胸甲、6洞、5連、已鑑定", {"sockets": {"min": 6, "max": 6}, "links": {"min": 5}}),
        ("en", "Spine Bow; socket count at least 5; 4-link; uncorrupted",
         {"sockets": {"min": 5}, "links": {"min": 4}}),
        ("en", "Astral Plate; at least 4 sockets; 5 sockets or less", {"sockets": {"min": 4, "max": 5}}),
        ("tw", "瓦爾法衣、插槽數量5以下、6連", "連線下限超過總插槽上限"),
        ("tw", "胸甲、6白洞", "待確認"),
        ("tw", "胸甲、6洞、3紅2藍1綠", "待確認"),
        ("tw", "胸甲、7洞", "整數條件範圍"),
        ("tw", "胸甲、0洞", "整數條件範圍"),
        ("tw", "翠綠珠寶、2洞", "基底或類別"),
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
                assert query["filters"]["socket_filters"]["filters"] == expected
                if "已鑑定" in phrase:
                    assert query["filters"]["misc_filters"]["filters"]["identified"] == {"option": "true"}
                if "uncorrupted" in phrase:
                    assert query["filters"]["misc_filters"]["filters"]["corrupted"] == {"option": "false"}
            outputs.append({k: result[k] for k in ("realm", "phrase", "trade_json", "reasons", "live_query")})
        return outputs
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(main(Path(sys.argv[1])), ensure_ascii=False, indent=2))
