"""Check equivalent official and boot-scoped shorthand in the normal parser."""
import argparse
import json
from pathlib import Path

from concept_lookup import lookup
from match import CompositeMatcher
from semantic_plan import SemanticPlanner

MOVEMENT = "explicit.stat_2250533757"

CASES = (
    ("tw", "鞋子 25跑 30電抗", 25),
    ("tw", "鞋子跑速30up生命70", 30),
    ("tw", "鞋子 25%跑", 25),
    ("tw", "手套 25跑", None),
    ("tw", "25跑", None),
    ("tw", "鞋子跑25場", None),
    ("tw", "鞋子上綴25%跑", None),
    ("tw", "鞋子跑速最多30up", None),
    ("tw", "鞋子 30update 跑速", None),
    ("tw", "鞋子 25點跑", None),
    ("en", "boots 25跑 life 80", 25),
    ("en", "boots movement speed 30up", None),
    ("en", "boots 移動速度30up", 30),
)


def verify(database):
    outputs = []
    for realm in ("tw", "en"):
        matcher = CompositeMatcher(database, realm)
        try:
            info, = lookup(matcher.affixes, "跑")
            formal = info["official_wording"][realm]
            assert info["official_stat_id"] == MOVEMENT
            reverse, = lookup(matcher.affixes, formal)
            assert "跑" in {entry["alias"] for entry in reverse["reviewed_aliases"]}
            planner = SemanticPlanner(matcher)
            for locale, phrase, expected in CASES:
                if locale != realm:
                    continue
                plan = planner.plan(phrase)
                result = plan["preview"]
                query = result["trade_json"]
                if expected is None:
                    assert not query, plan
                else:
                    filters = {f["id"]: f["value"] for group in query["query"]["stats"] for f in group["filters"]}
                    assert filters[MOVEMENT] == {"min": expected}, plan
                    assert query["query"]["filters"]["type_filters"]["filters"]["category"]["option"] == "armour.boots"
                assert not result["live_query"]
                outputs.append({"expected_min": expected, "plan": plan})
        finally:
            matcher.affixes.db.close()
    return outputs


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("database", type=Path)
    args = cli.parse_args()
    print(json.dumps(verify(args.database), ensure_ascii=False, indent=2))
