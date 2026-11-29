"""Verify generation evidence independently from an expressible trade request."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def verify(database):
    cases = (
        ("tw", "紫晶戒指、顯性詞綴：+13 全能力以上、物等40以下", ["AllAttributes4"], 4),
        ("tw", "骸骨之戒、顯性詞綴：+13 全能力以上、物等32以下", [], 4),
        ("tw", "紫晶戒指、顯性詞綴：+17 全能力以上", [], 4),
        ("en", "Spine Bow; explicit affix: +13 to all attributes or more", [], 0),
        ("en", "Onyx Amulet; explicit affix: +21 to all attributes or more", None, None),
    )
    matchers = {realm: CompositeMatcher(database, realm) for realm in ("tw", "en")}
    outputs = []
    try:
        for realm, phrase, eligible, weighted_count in cases:
            result = preview(matchers[realm], phrase)
            assert result["trade_json"] and not result["live_query"], result
            (evidence,) = result["generation_evidence"]
            pool = evidence.get("verified_tag_pool")
            if eligible is None:
                assert pool is None
            else:
                assert pool["overlapping_positive_weight_mod_ids"] == eligible
                assert len(pool["rows"]) == 8
                assert sum(row["raw_weight"] > 0 for row in pool["rows"]) == weighted_count
                assert all(row["side"] == "Suffix" for row in pool["rows"])
                if eligible:
                    assert any((row["mod_id"], row["item_level"], row["raw_weight"])
                               == ("AllAttributes4", 33, 400) for row in pool["rows"])
            outputs.append({k: result[k] for k in (
                "realm", "phrase", "trade_json", "generation_evidence", "reasons", "live_query",
            )})
        return outputs
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(verify(Path(sys.argv[1])), ensure_ascii=False, indent=2))
