"""Check source-attested aliases against the same archived marketplace identities."""
import json
from pathlib import Path
import sys

from jsonschema import validate

from match import CompositeMatcher
from semantic_plan import SemanticPlanner


def verify(database):
    tw, en = (CompositeMatcher(database, realm) for realm in ("tw", "en"))
    schema = json.loads(Path(__file__).with_name("semantic-plan.schema.json").read_text())
    try:
        planner = SemanticPlanner(tw)
        historical = SemanticPlanner(tw, aliases=False)
        english = SemanticPlanner(en)
        rows = []
        for alias, canonical in (("AA盾", "幻芒聖盾"), ("ＡＡ盾未腐化", "幻芒聖盾未腐化"),
                                 ("AA盾物等至少81", "幻芒聖盾物等至少81")):
            plan, reference = planner.plan(alias), planner.plan(canonical)
            assert plan["status"] == "offline_preview" and not historical.plan(alias)["preview"]["trade_json"]
            assert plan["preview"]["trade_json"] == reference["preview"]["trade_json"]
            assert plan["nodes"][0]["origin"] == "reviewed_player_identity"
            rows.append({"input": alias, "reference": canonical, "plan": plan})
        for raw in ("AA", "xAA盾", "AA盾或幻芒聖盾", "AA盾假插槽", "稀有裝備AA盾",
                    "我趕快去收一個ＡＡ盾好了，好像有點吸引人"):
            plan = planner.plan(raw)
            assert not plan["preview"]["trade_json"]
            rows.append({"input": raw, "plan": plan})
        plan = english.plan("AA盾")
        assert not plan["preview"]["trade_json"] and not english.identity_aliases
        rows.append({"input": "AA盾", "plan": plan})
        for row in rows:
            plan = row["plan"]
            assert not plan["preview"]["live_query"] and not plan["delegated"]
            assert all(plan["raw"][node["start"]:node["end"]] == node["raw"] for node in plan["nodes"])
            validate(plan, schema)
        return [{"input": row["input"], "realm": row["plan"]["realm"], "reference": row.get("reference"),
                 "nodes": row["plan"]["nodes"], "reasons": row["plan"]["preview"]["reasons"],
                 "trade_json": row["plan"]["preview"]["trade_json"], "live_query": False} for row in rows]
    finally:
        tw.affixes.db.close()
        en.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(verify(Path(sys.argv[1])), ensure_ascii=False, indent=2))
