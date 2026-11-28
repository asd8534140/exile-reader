"""Verify preservation of official panel evidence and options in the offline plan."""
import argparse
import importlib.util
import json
from pathlib import Path
from statistics import quantiles
from time import perf_counter

from jsonschema import validate

from match import CompositeMatcher
from semantic_plan import SemanticPlanner, item_filters_preserved


CASES = (
    ("tw", "頭盔 三洞全白洞物等大於78", "offline_preview",
     [("socket_filters.sockets", {"min": 3, "max": 3}),
      ("socket_filters.sockets", {}), ("misc_filters.ilvl", {"min": 79})], 0),
    ("en", "bow elemental dps at most 474 item level at least 75", "offline_preview",
     [("weapon_filters.edps", {"max": 474}), ("misc_filters.ilvl", {"min": 75})], 0),
    ("tw", "手套 未腐化 已腐化 物等78", "needs_confirmation",
     [("misc_filters.ilvl", {"min": 78})], 1),
    ("tw", "雙手劍每秒攻擊次數至少1.35月光印記", "needs_confirmation",
     [("weapon_filters.aps", {"min": 1.35})], 1),
    ("en", "amulet required dexterity at most 77 quiet eclipse", "needs_confirmation",
     [("req_filters.dex", {"max": 77})], 1),
    ("tw", "胸甲五連或總插槽數四", "needs_confirmation",
     [("socket_filters.links", {"min": 5}), ("socket_filters.sockets", {"min": 4, "max": 4})], 0),
    ("tw", "頭盔物等大於84以下", "needs_confirmation", [], 0),
    ("en", "gloves 3 sockets 4L all sockets white", "needs_confirmation",
     [("socket_filters.sockets", {"min": 3, "max": 3}),
      ("socket_filters.links", {"min": 4}), ("socket_filters.sockets", {})], 3),
)


def run(database, planner_class, schema=None):
    output, durations = [], []
    for realm in ("tw", "en"):
        matcher = CompositeMatcher(database, realm)
        try:
            planner = planner_class(matcher)
            for case_realm, raw, expected_status, expected_panels, partial in CASES:
                if case_realm != realm:
                    continue
                start = perf_counter()
                plan = planner.plan(raw)
                durations.append((perf_counter() - start) * 1000)
                preview = plan["preview"]
                panels = [(n["field"], n["bounds"]) for n in plan["nodes"]
                          if n["type"] == "PANEL" and "bounds" in n]
                assert plan["raw"] == raw and not preview["live_query"] and not plan["delegated"]
                assert all(raw[n["start"]:n["end"]] == n["raw"] for n in plan["nodes"])
                if schema:
                    validate(plan, schema)
                    assert plan["status"] == expected_status and panels == expected_panels, plan
                    if plan["status"] == "needs_confirmation":
                        assert len(preview["item_bounds"]) == partial, plan
                    if any(n.get("semanticOnly") for n in plan["nodes"] if n["type"] == "PANEL"):
                        assert any(x["reason"] == "panel_validation" for x in plan["clarifications"])
                    if preview["trade_json"]:
                        assert item_filters_preserved(plan["nodes"], preview["trade_json"]["query"])
                output.append({"raw": raw, "realm": realm, "expected_status": expected_status,
                               "expected_panels": expected_panels, "status": plan["status"],
                               "panels": panels, "nodes": plan["nodes"], "item_bounds": preview["item_bounds"],
                               "trade_json": preview["trade_json"], "reasons": preview["reasons"],
                               "conditionGraph": plan["conditionGraph"], "live_query": False})
        finally:
            matcher.affixes.db.close()
    return {"correct_status": sum(row["status"] == row["expected_status"] for row in output),
            "retained_panel_atoms": sum(len(row["panels"]) for row in output),
            "warm_p95_ms": round(quantiles(durations, n=20, method="inclusive")[18], 3), "cases": output}


def verify_preservation():
    def query(section, field, value):
        return {"filters": {section: {"filters": {field: value}}}}

    nodes = [{"type": "PANEL", "field": "socket_filters.sockets",
              "bounds": {"min": 4, "max": 4}, "allWhite": True}]
    assert not item_filters_preserved(nodes, {"filters": {}})
    assert not item_filters_preserved(nodes, query("socket_filters", "links", {"min": 4, "max": 4, "w": 4}))
    assert not item_filters_preserved(nodes, query("socket_filters", "sockets", {"min": 4, "max": 4}))
    assert not item_filters_preserved(nodes, query("socket_filters", "sockets", {"min": 3, "max": 4, "w": 3}))
    assert item_filters_preserved(nodes, query("socket_filters", "sockets", {"min": 4, "max": 4, "w": 4}))
    options = [{"type": "OPTION", "field": "misc_filters.corrupted", "value": "false"}]
    assert not item_filters_preserved(options, query("misc_filters", "corrupted", {"option": "true"}))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("database", type=Path)
    parser.add_argument("--before", type=Path, required=True)
    cli = parser.parse_args()
    spec = importlib.util.spec_from_file_location("baseline", cli.before)
    baseline = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(baseline)
    verify_preservation()
    schema = json.loads(Path(__file__).with_name("semantic-plan.schema.json").read_text())
    print(json.dumps({"before": run(cli.database, baseline.SemanticPlanner),
                      "after": run(cli.database, SemanticPlanner, schema)}, ensure_ascii=False, indent=2))
