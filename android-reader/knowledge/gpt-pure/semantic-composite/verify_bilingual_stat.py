"""Validate cross-language lookup and scoped use against a fixed prior parser."""
import argparse
import importlib.util
import json
from pathlib import Path

from jsonschema import validate

from concept_lookup import lookup
from match import CompositeMatcher
from semantic_plan import SemanticPlanner


STAT_ID = "explicit.stat_2250533757"
HERE = Path(__file__).resolve().parent


def verify(database, prior):
    schema = json.loads((HERE / "semantic-plan.schema.json").read_text())
    fixture = json.loads((HERE / "bilingual-stat-public-cases.json").read_text())
    rows = []
    groups = {
        "tw": ("鞋子移動速度至少30%生命至少70", ("鞋子MS至少30%生命至少70", "鞋子30%移速生命至少70"),
               ("鞋子召喚物30%移速", "戒指30%移速", "MS30%", "鞋子30%移速或戒指生命70")),
        "en": ("boots movement speed at least 30% life at least 70", ("boots 30%+ MS life at least 70",),
               ("boots 30ms", "boots minions have 30% MS", "gloves 30% MS", "boots -30% MS or gloves")),
    }
    for realm, (canonical, equivalent, negatives) in groups.items():
        matcher = CompositeMatcher(database, realm)
        try:
            planner, baseline = SemanticPlanner(matcher), prior(matcher)
            names = ["MS", "Movement Speed", "移動速度", "移速", "跑速", STAT_ID]
            found = lookup(matcher.affixes, "movement_speed")
            assert len(found) == 1 and found[0]["official_stat_id"] == STAT_ID
            for alias in names + list(found[0]["official_wording"].values()):
                assert lookup(matcher.affixes, alias) == found, alias
            assert not lookup(matcher.affixes, "30 milliseconds")
            canonical_json = planner.plan(canonical)["preview"]["trade_json"]
            assert canonical_json
            for text in equivalent:
                assert planner.plan(text)["preview"]["trade_json"] == canonical_json, text
            for text in negatives:
                plan = planner.plan(text)
                assert not plan["preview"]["trade_json"], text
                if "召喚物" in text or "minions" in text or "30ms" in text:
                    assert not any(node.get("origin") == "reviewed_bilingual_stat" for node in plan["nodes"]), text
            for case in (row for row in fixture["cases"] if row["realm"] == realm):
                evidence = {}
                for name, engine in (("baseline", baseline), ("current", planner)):
                    report = engine.plan(case["raw"])
                    validate(report, schema)
                    assert not report["delegated"] and not report["preview"]["live_query"]
                    assert bool(report["preview"]["trade_json"]) == case["full"]
                    nodes = report["nodes"]
                    assert all(case["raw"][n["start"]:n["end"]] == n["raw"] for n in nodes)
                    bound = [n for n in nodes if n.get("ids") == [STAT_ID]]
                    hit = any(n["raw"] == case["span"] and n["comparison"] == "min"
                              and n["number"] == case["min"] for n in bound)
                    evidence[name] = {"span_hit": hit, "movement_speed_nodes": bound, "full": case["full"]}
                assert evidence["current"]["span_hit"], case
                rows.append(case | evidence)
        finally:
            matcher.affixes.db.close()
    return rows


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("database", type=Path)
    parser.add_argument("baseline", type=Path)
    args = parser.parse_args()
    spec = importlib.util.spec_from_file_location("prior_semantic_plan", args.baseline)
    prior = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(prior)
    print(json.dumps(verify(args.database, prior.SemanticPlanner), ensure_ascii=False, indent=2))
