#!/usr/bin/env python3
"""Verify intended aliases, official wording, combined requirements and package rollback."""
import importlib.util
import json
from pathlib import Path
import sys
import tempfile

from aspects import connect, describe, lookup, match

KB = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(KB))
from import_check import read_archive, set_selection, store


def main(database, old_archive, new_archive):
    spec = importlib.util.spec_from_file_location("affix_r5", KB / "affix-audit" / "semantic.py")
    r5 = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(r5)
    matcher = r5.Matcher(database, "tw")
    db = connect(database)
    cases = {}
    for phrase, stat_id, level in (
        ("傲貓祝福", "explicit.effect_771254875", None),
        ("３０等傲貓祝福", "explicit.effect_771254875", 30),
        ("賦予等級20的飛羽祝福", "explicit.effect_3115071909", 20),
        ("蟹將祝福30級", "explicit.effect_3385179923", 30),
        ("Level 20 Aspect of the Spider", "explicit.effect_149184016", 20),
        ("Grants Level # Aspect of the Avian", "explicit.effect_3115071909", None),
        ("21等毒蛛祝福", "explicit.effect_149184016", 21),
    ):
        result = lookup(db, phrase)
        assert result["stat_id"] == stat_id and result["condition"]["skill_level"] == level
        assert result["matching_beastcraft_levels"] == (
            [20, 30] if level is None else [level] if level in (20, 30) else []
        ), result
        reverse = describe(db, stat_id)
        assert {x["realm"] for x in reverse["labels"]} == {"tw", "en"}
        cases[phrase] = result["condition"] | {"id": stat_id, "levels": result["matching_beastcraft_levels"]}
    assert lookup(db, "野獸祝福") is None and lookup(db, "傲貓") is None
    assert lookup(db, "不要30等傲貓祝福") is None
    assert describe(db, "implicit.effect_771254875") is None
    query = "紫晶戒指、生命至少70、三抗總和39、30等傲貓祝福"
    combined = match(matcher, query)
    assert combined["base"] == "紫晶戒指" and not combined["needs_confirmation"]
    assert {(c["concept"], c["value"]) for c in combined["conditions"]} == {
        ("maximum_life", 70), ("elemental_resistance_total", 39)}
    skill, = combined["granted_skills"]
    assert skill["condition"] == {"operator": "exact", "skill_level": 30}
    unknown = match(matcher, "紫晶戒指、不要30等傲貓祝福、罕見未知條件9")
    assert unknown["needs_confirmation"] and not unknown["granted_skills"]
    assert "不要30等傲貓祝福" in unknown["leftover"]
    matcher.db.close()
    db.close()

    before = read_archive(old_archive)[0]["catalog_sha256"]
    after = read_archive(new_archive)[0]["catalog_sha256"]
    with tempfile.TemporaryDirectory() as temp:
        root = Path(temp)
        store(root, old_archive)
        store(root, new_archive)
        pointer = root / "state.json"
        assert json.loads(pointer.read_text()) == {"current": after, "previous": before}
        set_selection(pointer, before, after)
        assert json.loads(pointer.read_text())["current"] == before
    print(json.dumps({"lookups": cases, "combined": {"phrase": query, "result": combined},
                      "unknown_preserved": unknown["leftover"], "actual_update_rollback_pass": True},
                     ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main(*(Path(value) for value in sys.argv[1:]))
