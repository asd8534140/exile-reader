"""Keep unsupported tier tokens separate from scalar stat values."""
import argparse
import importlib.util
import json
from pathlib import Path

from match import CompositeMatcher
from semantic_plan import SemanticPlanner


CASES = (
    ("en", "Rare boots with T2 movement speed have +30% MS.", None,
     "https://www.reddit.com/r/pathofexile/comments/1be1725"),
    ("en", "If you add Tier 2 movement speed (+30%), the value jumps up to 1.5 ex.", None,
     "https://www.reddit.com/r/pathofexile/comments/phy6tj"),
    ("tw", "破到T1生命、混抗、回復率、跑速都可以賣2-8D", None,
     "https://www.ptt.cc/bbs/PathofExile/M.1785660141.A.F5C.html"),
    ("tw", "鞋子T2生命", None, None),
    ("en", "boots T1 life", None, None),
    ("en", "boots tier 2 movement speed", None, None),
    ("tw", "鞋子2%移速", 2, None),
    ("tw", "戒指等於-12混抗", -12, None),
    ("en", "boots 3L30% MS", 30, None),
)


def verify(database, prior):
    rows = []
    for realm in ("tw", "en"):
        matcher = CompositeMatcher(database, realm)
        try:
            planners = {"before": prior(matcher), "after": SemanticPlanner(matcher)}
            for lang, raw, expected_value, source in CASES:
                if realm != lang:
                    continue
                evidence = {}
                for label, planner in planners.items():
                    plan = planner.plan(raw)
                    nodes = plan["nodes"]
                    assert all(raw[n["start"]:n["end"]] == n["raw"] for n in nodes)
                    assert not plan["delegated"] and not plan["preview"]["live_query"]
                    evidence[label] = {"full": bool(plan["preview"]["trade_json"]), "nodes": nodes}
                after = evidence["after"]
                assert after["full"] == (expected_value is not None), raw
                stat_values = [node["number"] for node in after["nodes"] if node["type"] == "STAT"]
                if expected_value is not None:
                    assert stat_values == [expected_value], raw
                else:
                    assert not any(value in (1, 2) for value in stat_values), raw
                rows.append({"realm": realm, "raw": raw, "source": source, "expected_value": expected_value} | evidence)
        finally:
            matcher.affixes.db.close()
    return rows


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("database", type=Path)
    parser.add_argument("baseline", type=Path)
    args = parser.parse_args()
    spec = importlib.util.spec_from_file_location("prior_tier_semantic_plan", args.baseline)
    prior = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(prior)
    print(json.dumps(verify(args.database, prior.SemanticPlanner), ensure_ascii=False, indent=2))
