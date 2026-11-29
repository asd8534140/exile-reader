"""Check bilingual class identity stays intact through trade compilation."""
import argparse
import json
from pathlib import Path

from match import CompositeMatcher
from semantic_plan import SemanticPlanner

CASES = (
    ("tw", "boots 跑速30%", "armour.boots", None),
    ("tw", "helmet 生命80", "armour.helmet", None),
    ("tw", "quiver 火抗30%", "armour.quiver", None),
    ("tw", "Body Armour 六連", "armour.chest", None),
    ("tw", "ring life 80", None, "accessory.ring"),
    ("tw", "Bone Ring life 80", None, None),
    ("en", "鞋子 25% MS", "armour.boots", None),
    ("en", "項鍊 chaos resistance >= 25%", "accessory.amulet", None),
    ("en", "頭盔 life 80", "armour.helmet", None),
    ("en", "戒指 life 80", None, "accessory.ring"),
    ("en", "胸甲 life 80", None, "armour.chest"),
    ("en", "boots and 頭盔 life 80", None, None),
    ("en", "shield 25% MS", None, None),
)


def verify(database):
    outputs = []
    for realm in ("tw", "en"):
        matcher = CompositeMatcher(database, realm)
        try:
            model = SemanticPlanner(matcher)
            for locale, phrase, category, collision in CASES:
                if locale != realm:
                    continue
                plan = model.plan(phrase)
                trade = plan["preview"]["trade_json"]
                assert not plan["preview"]["live_query"]
                if category:
                    (slot,) = [node for node in plan["nodes"] if node["type"] == "SLOT"]
                    assert slot["category"] == category
                    trade_category = trade["query"]["filters"]["type_filters"]["filters"]["category"]
                    assert trade_category == {"option": category} and "type" not in trade["query"], plan
                elif collision:
                    assert not trade and any(
                        node.get("categoryCandidate") == collision for node in plan["nodes"]
                    ), plan
                elif phrase.startswith("Bone Ring"):
                    assert trade["query"]["type"] == "骸骨之戒", plan
                else:
                    assert trade is None, plan
                outputs.append({"category": category, "collision": collision, "plan": plan})
        finally:
            matcher.affixes.db.close()
    return outputs


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("database", type=Path)
    args = cli.parse_args()
    print(json.dumps(verify(args.database), ensure_ascii=False, indent=2))
