"""Verify scoped condition graphs without evaluating unsupported boolean queries."""
import argparse
import importlib.util
import json
from pathlib import Path
from time import perf_counter

from jsonschema import validate

from match import CompositeMatcher
from semantic_plan import SemanticPlanner


CASES = (
    ("tw", "頭盔生命至少66或手套物等至少80", "OR", "branch_local", [], [["頭盔"], ["手套"]]),
    ("tw", "鞋子生命至少67或跑速至少29%", "OR", "ambiguous", [], [["鞋子"], []]),
    ("tw", "胸甲物等81或（手套四洞或鞋子跑速至少21%）", "UNRESOLVED", "ambiguous", [], None),
    ("tw", "手套生命至少69且火抗至少34%", "AND", "shared", ["手套"], None),
    ("en", "boots 3 sockets or helmet item level at most 83", "OR", "branch_local", [],
     [["boots"], ["helmet"]]),
    ("en", "amulet life at least 62 and fire resistance at least 24% or gloves 4 sockets",
     "UNRESOLVED", "ambiguous", [], None),
    ("en", "helmet item level at least 76 without energy shield", "UNRESOLVED", "ambiguous", [], None),
    ("en", "gloves or chest armour", "OR", "ambiguous", [], [["gloves"], []]),
    ("en", "gloves or bow", "OR", "branch_local", [], [["gloves"], ["bow"]]),
    ("en", "item level at least 80 or 4 sockets", "OR", "none", [], [[], []]),
)


def run(database, planner_class, schema=None):
    rows = []
    for realm in ("tw", "en"):
        matcher = CompositeMatcher(database, realm)
        try:
            planner = planner_class(matcher)
            for case_realm, raw, expected_operator, expected_resolution, expected_shared, expected_branches in CASES:
                if case_realm != realm:
                    continue
                start = perf_counter()
                plan = planner.plan(raw)
                elapsed_ms = (perf_counter() - start) * 1000
                graph, nodes = plan["conditionGraph"], plan["nodes"]
                shared = [nodes[i]["raw"] for i in graph["scopeNodeIndices"]]
                branch_identities = None
                if graph["operator"] == "OR":
                    branch_identities = [
                        [nodes[c["nodeIndex"]]["raw"] for c in branch["children"]
                         if nodes[c["nodeIndex"]]["type"] in {"BASE", "SLOT", "UNIQUE"}]
                        for branch in graph["children"]
                    ]
                correct = ((graph["operator"], graph.get("scopeResolution"), shared, branch_identities) ==
                           (expected_operator, expected_resolution, expected_shared, expected_branches))
                ready = plan["status"] == "offline_preview"
                assert ready == (expected_operator == "AND"), plan
                assert not plan["delegated"] and not plan["preview"]["live_query"]
                if schema:
                    validate(plan, schema)
                    assert correct, plan
                    assert [nodes[i]["operator"] for i in graph["connectiveNodeIndices"]] == graph["connectives"]
                    assert all(raw[node["start"]:node["end"]] == node["raw"] for node in nodes)
                rows.append({"raw": raw, "realm": realm, "nodes": nodes, "graph": graph,
                             "shared": shared, "branch_identities": branch_identities,
                             "expected_shared": expected_shared, "expected_branches": expected_branches,
                             "expected_operator": expected_operator, "expected_resolution": expected_resolution,
                             "correct": correct, "ready": ready, "elapsed_ms": round(elapsed_ms, 3),
                             "reasons": plan["preview"]["reasons"], "live_query": False})
        finally:
            matcher.affixes.db.close()
    return {"graph_correct": sum(row["correct"] for row in rows),
            "shared_scope_correct": sum(row["shared"] == row["expected_shared"] for row in rows),
            "ready": sum(row["ready"] for row in rows), "cases": rows}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("database", type=Path)
    parser.add_argument("--before", required=True, type=Path)
    args = parser.parse_args()
    spec = importlib.util.spec_from_file_location("baseline", args.before)
    baseline = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(baseline)
    schema = json.loads(Path(__file__).with_name("semantic-plan.schema.json").read_text())
    print(json.dumps({"before": run(args.database, baseline.SemanticPlanner),
                      "after": run(args.database, SemanticPlanner, schema)}, ensure_ascii=False, indent=2))
