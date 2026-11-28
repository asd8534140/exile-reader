#!/usr/bin/env python3
"""Check exact-wording additions, held candidates and real archive rollback."""
import json
from pathlib import Path
import sqlite3
import sys
import tempfile

KB = Path(__file__).resolve().parent.parent
sys.path[:0] = [str(KB), str(KB / "affix-audit")]
from import_check import read_archive, set_selection, store
from semantic import Matcher


def main(old_zip, new_zip, scan):
    old, _ = read_archive(old_zip)
    new, _ = read_archive(new_zip)
    held = json.loads(scan.read_text())["ambiguous"]
    with tempfile.TemporaryDirectory() as folder:
        root = Path(folder)
        store(root, old_zip)
        store(root, new_zip)
        pointer = root / "state.json"
        before, after = old["catalog_sha256"], new["catalog_sha256"]
        assert json.loads(pointer.read_text()) == {"current":after,"previous":before}
        set_selection(pointer,before,after)
        assert json.loads(pointer.read_text()) == {"current":before,"previous":after}
        with sqlite3.connect(root/(after+".sqlite")) as db:
            assert db.execute("""
                SELECT COUNT(*),COUNT(DISTINCT stat_id),SUM(line_count>1)
                FROM affix_stat_wording_link
            """).fetchone() == (200,25,3)
            assert db.execute("""
                SELECT COUNT(*) FROM affix_stat_wording_link l
                JOIN stats en ON en.id=l.stat_id AND en.realm='en'
                JOIN stats tw ON tw.id=l.stat_id AND tw.realm='tw'
            """).fetchone() == (200,)
            assert db.execute("""
                SELECT COUNT(*) FROM affix_stat_wording_link l
                JOIN affix_grant_wording_link g ON g.source=l.source AND g.mod_id=l.mod_id
            """).fetchone() == (0,)
            for record in held:
                assert not db.execute("""
                    SELECT 1 FROM affix_stat_wording_link WHERE source=? AND mod_id=?
                """,(record["source"],record["mod_id"])).fetchone(), record
            details = {}
            for key, expected in [
                ("ChillingConfluxInfluence1__",("explicit.stat_1190121450|1","exact",1)),
                ("DoubleMinionLimitsUnique_1",("explicit.stat_56473917|1","exact",2)),
                ("JewelUniqueAllocateDisconnectedPassives",("explicit.stat_1725885727","exact",2)),
                ("ChanceToFreeze1",("explicit.stat_2309614417","range_template",1)),
            ]:
                actual = db.execute("""
                    SELECT stat_id,wording_match,line_count FROM affix_stat_wording_link WHERE mod_id=?
                """,(key,)).fetchone()
                assert actual == expected,(key,actual)
                details[key] = actual
            assert len(held) == 4
        matcher = Matcher(root/(after+".sqlite"), "en")
        try:
            effect = matcher.exact("You have Chilling Conflux for 3 seconds every 8 seconds")
            assert "explicit.stat_1190121450|1" in effect["official_ids"]
            result = matcher.describe("explicit.stat_1190121450|1")
            assert any(row["mod_id"] == "ChillingConfluxInfluence1__" for row in result["wording_pool_links"])
        finally:
            matcher.db.close()
    print(json.dumps({"samples":details,"all_have_two_realms":True,"reverse_lookup_pass":True,"held":held,
                      "actual_update_rollback_pass":True},ensure_ascii=False,indent=2))


if __name__ == "__main__":
    main(*(Path(p) for p in sys.argv[1:]))
