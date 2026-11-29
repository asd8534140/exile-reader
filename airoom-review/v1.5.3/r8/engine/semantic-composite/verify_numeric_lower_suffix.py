"""Verify that a percent-plus lower bound preserves the exact typed condition."""
import json
from pathlib import Path
import sys

from jsonschema import validate

from match import CompositeMatcher
from semantic_plan import SemanticPlanner
from verify_semantic_plan import projection


CASES = (
    ("tw", "鞋子27%+跑速生命至少62",
     {"explicit.stat_2250533757": {"min": 27}, "pseudo.pseudo_total_life": {"min": 62}}),
    ("tw", "戒指35%+火抗生命65以上",
     {"pseudo.pseudo_total_fire_resistance": {"min": 35}, "pseudo.pseudo_total_life": {"min": 65}}),
    ("en", "boots 29%+ movement speed 71 life or more",
     {"explicit.stat_2250533757": {"min": 29}, "pseudo.pseudo_total_life": {"min": 71}}),
    ("tw", "鞋子最多30%+移動速度", None),
    ("tw", "戒指70%+生命", None),
    ("tw", "鞋子30%+跑速至少42", None),
    ("en", "boots 25%+ movement speed or less", None),
    ("en", "boots 30%+ movement speed or 60 life", None),
    ("en", "Boots: go for 30%+ movement speed.", None),
)


def verify(database):
    schema = json.loads(Path(__file__).with_name("semantic-plan.schema.json").read_text())
    results = []
    for realm in ("tw", "en"):
        matcher = CompositeMatcher(database, realm)
        try:
            planner = SemanticPlanner(matcher)
            for lang, raw, expected in CASES:
                if lang != realm:
                    continue
                plan = planner.plan(raw)
                result = plan["preview"]
                validate(plan, schema)
                assert plan["raw"] == raw and not result["live_query"] and not plan["delegated"]
                assert all(raw[n["start"]:n["end"]] == n["raw"] for n in plan["nodes"])
                actual = projection(result)
                if expected:
                    assert result["trade_json"] and all(actual.get(k) == v for k, v in expected.items()), plan
                else:
                    assert not result["trade_json"]
                if raw.startswith("Boots:"):
                    assert any(node.get("number") == 30 and node.get("comparison") == "min"
                               and node.get("ids") == ["explicit.stat_2250533757"] for node in plan["nodes"]), plan
                results.append({"realm": realm, "raw": raw, "expected": expected, "nodes": plan["nodes"],
                                "trade_json": result["trade_json"], "reasons": result["reasons"], "live_query": False})
        finally:
            matcher.affixes.db.close()
    return results


if __name__ == "__main__":
    print(json.dumps(verify(Path(sys.argv[1])), ensure_ascii=False, indent=2))
