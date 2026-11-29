"""Protect the threshold and Boolean scope of unresolved attribute sums."""
import argparse
import json
from pathlib import Path

from match import CompositeMatcher
from semantic_plan import SemanticPlanner
from trade_attribute_sum import COMPONENTS

CASES = (
    ("en", "Onyx Amulet, Sum of Strength, Dexterity, and Intelligence 140 or less, life at least 60",
     ("max", 140), "AND", 60),
    ("en", "boots sum of strength,dexterity and intelligence >120", ("gt", 120), "AND", None),
    ("en", "boots sum of the three attributes 120 or more", ("min", 120), "AND", None),
    ("tw", "黑曜護身符 力敏智加總至少116 生命70以上", ("min", 116), "AND", 70),
    ("tw", "紫晶戒指 三項屬性總和等於82", ("exact", 82), "AND", None),
    ("tw", "紫晶戒指 力敏智合計至少90.5", (None, None), "AND", None),
    ("tw", "紫晶戒指 力敏智總和至少100以下", (None, None), "AND", None),
    ("tw", "紫晶戒指 力敏智合計90%以上", None, "AND", None),
    ("tw", "紫晶戒指 力敏智合計90-100", None, "AND", None),
    ("en", "gloves sum of the three attributes 100 or fire resistance at least 30%", ("min", 100), "OR", None),
)


def verify(database):
    records = []
    for realm in ("tw", "en"):
        matcher = CompositeMatcher(database, realm)
        try:
            planner = SemanticPlanner(matcher)
            for locale, phrase, threshold, logic, life in CASES:
                if locale != realm:
                    continue
                plan = planner.plan(phrase)
                result = plan["preview"]
                assert not result["trade_json"] and not result["live_query"], plan
                graph = plan["conditionGraph"]
                assert graph["operator"] == logic, plan
                groups = [node for node in plan["nodes"] if node["type"] == "GROUP"]
                if threshold is None:
                    assert not groups, plan
                else:
                    (node,) = groups
                    assert phrase[node["start"]:node["end"]] == node["raw"]
                    group = node["group"]
                    assert (group.get("operator"), group.get("value")) == threshold, plan
                    assert {entry["official_id"] for entry in group["component_candidates"]} == set(dict(COMPONENTS).values())
                    if logic == "AND":
                        (parsed,) = result["parsed"]["unresolved_groups"]
                        assert parsed["text"] == node["raw"]
                        assert any(child["operator"] == "SUM" for child in graph["children"])
                    else:
                        assert not result["parsed"]["unresolved_groups"] and not result["parsed"]["conditions"]
                if life is not None:
                    assert any(row["concept"] == "maximum_life" and row["value"] == life
                               for row in result["parsed"]["conditions"]), plan
                records.append({"expected_threshold": threshold, "logic": logic, "expected_life_min": life, "plan": plan})
        finally:
            matcher.affixes.db.close()
    return records


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("database", type=Path)
    args = cli.parse_args()
    print(json.dumps(verify(args.database), ensure_ascii=False, indent=2))
