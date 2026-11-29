#!/usr/bin/env python3
"""Verify the signed craft ranges and both official wording records per recipe."""
import json
from pathlib import Path
import sqlite3
import sys


def main(database):
    source = Path(__file__).resolve().with_name("recipes.json")
    data = json.loads(source.read_text())
    evidence = {}
    with sqlite3.connect(database.resolve().as_uri()+"?mode=ro",uri=True) as db:
        for recipe in data["variants"]:
            scope = recipe["scope"]
            rows = dict(db.execute("SELECT realm,text FROM stats WHERE id=?", (recipe["stat_id"],)))
            assert rows.keys() == {"en","tw"}
            assert rows["en"].startswith("Non-Channelling" if scope=="non_channelling" else "Channelling")
            assert rows["tw"].startswith("非引導") == (scope=="non_channelling")
            values = sorted({value for lo, hi in recipe["ranges"] for value in range(lo,hi+1)})
            assert values == ([-7,-6,-5,-4] if scope=="non_channelling" else [-3,-2,-1])
            evidence[scope] = {"wordings":rows,"stat_id":recipe["stat_id"],"craftable_values":values}
        assert db.execute("""
            SELECT en FROM paired_entities WHERE kind='base' AND tw='紫晶戒指'
        """).fetchone() == ("Amethyst Ring",)
        assert db.execute("SELECT COUNT(*) FROM stats WHERE id='explicit.stat_1853636813'").fetchone() == (2,)
    print(json.dumps(evidence,ensure_ascii=False,indent=2))


if __name__ == "__main__":
    main(Path(sys.argv[1]))
