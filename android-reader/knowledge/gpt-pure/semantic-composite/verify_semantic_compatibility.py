"""Compare the paired five-layer versions and the original offline backend."""
import argparse
import importlib.util
import json
from pathlib import Path
import sys

from match import CompositeMatcher
import semantic_plan
from trade_preview import preview
from verify_semantic_plan import evaluate, projection


def node_atoms(plan):
    return {(key, node.get("number")) for node in plan["nodes"] for key in node.get("ids", ())}


def compare(database, before_path):
    spec = importlib.util.spec_from_file_location("frozen_semantic_plan", before_path)
    old = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(old)
    original = sys.modules["semantic_plan"]
    parent = Path(__file__).resolve().parent
    fixture = json.loads((parent / "semantic-compatibility-cases.json").read_text())
    reports = {"catalog": fixture["catalog"], "before": fixture["before"], "regressions": [], "cases": []}
    for filename in ("semantic-plan-fixtures.json", "semantic-plan-held-20261127.json"):
        comparison = {}
        try:
            for name, engine, module in (("legacy", "legacy", old), ("before", "layered", old),
                                         ("after", "layered", original)):
                sys.modules["semantic_plan"] = module
                comparison[name] = evaluate(database, engine, parent / filename)
        finally:
            sys.modules["semantic_plan"] = original
        after = comparison["after"]["cases"]
        for baseline in ("legacy", "before"):
            for a, b in zip(comparison[baseline]["cases"], after, strict=True):
                assert not a["correct"] or b["correct"], (baseline, a, b)
        assert comparison["after"]["wrong_ready"] == 0
        reports["regressions"].append({"file": filename, "versions": {
            key: {k: v for k, v in value.items() if k != "cases"} for key, value in comparison.items()
        }})

    matchers = {realm: CompositeMatcher(database, realm) for realm in ("tw", "en")}
    try:
        models = {label: {realm: module.SemanticPlanner(m) for realm, m in matchers.items()}
                  for label, module in (("before", old), ("after", semantic_plan))}
        metrics = {label: dict(tp=0, fp=0, fn=0, full=0, rejects=0, wrong_ready=0)
                   for label in models}
        for realm, raw, ready, expected in fixture["cases"]:
            wanted = set(expected.items()) if expected is not None else None
            case = {"realm": realm, "raw": raw, "expected": expected}
            for label, model_by_realm in models.items():
                plan = model_by_realm[realm].plan(raw)
                actual_ready = bool(plan["preview"]["trade_json"])
                actual = node_atoms(plan)
                if wanted is not None:
                    metrics[label]["tp"] += len(actual & wanted)
                    metrics[label]["fp"] += len(actual - wanted)
                    metrics[label]["fn"] += len(wanted - actual)
                if ready:
                    metrics[label]["full"] += actual_ready and actual == wanted
                else:
                    metrics[label]["rejects"] += not actual_ready
                metrics[label]["wrong_ready"] += actual_ready and (not ready or actual != wanted)
                if label == "after":
                    assert actual_ready == ready and (wanted is None or actual == wanted), (case, plan["nodes"])
                    if "physical DPS" in raw:
                        assert projection(plan["preview"])["weapon_filters.pdps"] == {"min": 365}
                        assert any(n.get("role") == "PROP" for n in plan["nodes"])
                case[label] = {"nodes": plan["nodes"], "ready": actual_ready,
                               "trace": plan.get("candidateTrace"), "trade_json": plan["preview"]["trade_json"]}
            backend = preview(matchers[realm], raw)
            case["backend_candidates"] = backend["parsed"]["conditions"]
            reports["cases"].append(case)
        for counts in metrics.values():
            tp, fp, fn = (counts[k] for k in ("tp", "fp", "fn"))
            counts["f1"] = round(2 * tp / (2 * tp + fp + fn), 4)
            counts["recall"] = round(tp / (tp + fn), 4)
        reports["metrics"] = metrics
        return reports
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("database", type=Path)
    cli.add_argument("--before", type=Path, required=True)
    args = cli.parse_args()
    print(json.dumps(compare(args.database, args.before), ensure_ascii=False, indent=2))
