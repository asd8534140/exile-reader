#!/usr/bin/env python3
"""Verify Foulborn variant data through actual format-2 update and rollback."""
import json
from pathlib import Path
import sys

from verify_update import verify_pair


def check(db):
    assert db.execute("SELECT COUNT(*) FROM unique_foulborn_variant").fetchone() == (5,)
    assert db.execute("SELECT COUNT(*) FROM unique_foulborn_alias").fetchone() == (10,)
    expected = {
        "explicit.stat_3668351662": (10,15),
        "explicit.stat_2527686725": (25,50),
        "explicit.stat_3680664274": (5,10),
        "explicit.stat_860891010": (50,50),
        "explicit.stat_4116705863": (3,5),
    }
    rows = db.execute("SELECT stat_id,minimum,maximum FROM unique_foulborn_variant").fetchall()
    assert {row[0]:row[1:] for row in rows} == expected
    for stat_id in expected:
        assert db.execute("SELECT COUNT(*) FROM stats WHERE id=?", (stat_id,)).fetchone() == (2,)
    assert db.execute("PRAGMA integrity_check").fetchone() == ("ok",)
    return {"reviewed_variants":len(rows),"reviewed_aliases":10,
            "two_realm_official_ids":len(expected),"integrity_check":"ok"}


if __name__ == "__main__":
    print(json.dumps(verify_pair(*(Path(p) for p in sys.argv[1:]),check),ensure_ascii=False,indent=2))
