"""Verify explicit denomination and inclusive price through the public planner."""
import argparse
import json
from pathlib import Path

from match import CompositeMatcher
from semantic_plan import SemanticPlanner
from trade_preview import preview

CASES = (
    ("tw", "鞋子 跑速30% 標價不超過2神聖石", {"option": "divine", "max": 2}),
    ("tw", "紫晶戒指 生命80 直購價 150混沌石以下", {"option": "chaos", "max": 150}),
    ("tw", "紫晶戒指 直購價 1.5D內", {"option": "divine", "max": 1.5}),
    ("tw", "紫晶戒指 生命80 預算2D", None),
    ("tw", "紫晶戒指 標價最多2神聖石等值", None),
    ("tw", "紫晶戒指 標價2神聖石", None),
    ("tw", "紫晶戒指 標價最多0C", None),
    ("en", "Ring life at least 60, buyout price at most 40 chaos orbs",
     {"option": "chaos", "max": 40}),
    ("en", "boots 25% MS and listed price at most 1.25 divines",
     {"option": "divine", "max": 1.25}),
    ("en", "boots buyout price exactly 2 exalted orbs",
     {"option": "exalted", "min": 2, "max": 2}),
    ("en", "boots listed price at least 1d and buyout price 3 divine orbs or less",
     {"option": "divine", "min": 1, "max": 3}),
    ("en", "boots listed price at least 4d and buyout price at most 3d", None),
    ("en", "boots listed price at least 1d and buyout price at most 20c", None),
    ("en", "boots buyout price < 2 divine", None),
    ("en", "boots buyout price at most 2d or fire resistance 20%", None),
)


def verify(database):
    records = []
    for realm in ("tw", "en"):
        matcher = CompositeMatcher(database, realm)
        try:
            planner = SemanticPlanner(matcher)
            for locale, phrase, expected in CASES:
                if locale != realm:
                    continue
                plan = planner.plan(phrase)
                report = plan["preview"]
                trade = report["trade_json"]
                assert not report["live_query"]
                if expected is None:
                    assert not trade, plan
                else:
                    assert trade["query"]["filters"]["trade_filters"]["filters"]["price"] == expected, plan
                    normalized_clauses = "、".join(node.get("normalized", node["raw"]) for node in plan["nodes"]
                                                 if node["type"] != "OPERATOR")
                    assert preview(matcher, normalized_clauses)["trade_json"] == trade
                records.append({"expected": expected, "plan": plan})
        finally:
            matcher.affixes.db.close()
    return records


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("database", type=Path)
    args = cli.parse_args()
    print(json.dumps(verify(args.database), ensure_ascii=False, indent=2))
