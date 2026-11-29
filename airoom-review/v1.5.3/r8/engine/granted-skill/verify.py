#!/usr/bin/env python3
"""Check bilingual correspondence, source multiplicity and real archive rollback."""
import json
from pathlib import Path
import sqlite3
import sys
import tempfile

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from import_check import read_archive, set_selection, store


def main(old_zip, new_zip):
    old, _ = read_archive(old_zip)
    new, raw = read_archive(new_zip)
    with tempfile.TemporaryDirectory() as folder:
        root = Path(folder)
        store(root, old_zip)
        store(root, new_zip)
        pointer = root / "state.json"
        before, after = old["catalog_sha256"], new["catalog_sha256"]
        assert json.loads(pointer.read_text()) == {"current": after, "previous": before}
        set_selection(pointer, before, after)
        assert json.loads(pointer.read_text()) == {"current": before, "previous": after}

        with sqlite3.connect(root / (after + ".sqlite")) as db:
            assert db.execute("SELECT COUNT(*),COUNT(DISTINCT effect_id) FROM affix_grant_wording_link").fetchone() == (84,61)
            assert db.execute("""
                SELECT COUNT(*) FROM affix_grant_wording_link l
                JOIN stats t ON t.id=l.effect_id AND t.realm='tw'
                JOIN stats e ON e.id=l.effect_id AND e.realm='en'
                JOIN affix_pool p ON p.id=l.mod_id AND p.source=l.source
                WHERE json_array_length(p.ranges)=1 AND json_extract(p.ranges,'$[0]')=l.wording_en
            """).fetchone() == (84,)
            samples = {}
            for mod_id, expected in (
                ("GrantsDeathWishUnique__1__", (20, "explicit.effect_1543118831")),
                ("GrantsTouchOfGodUnique__1", (20, "explicit.effect_2753888557")),
                ("IcestormUniqueStaff12", (1, "explicit.effect_3952702255"))
            ):
                level, effect_id, tw, en = db.execute("""
                    SELECT l.skill_level,l.effect_id,t.text,e.text FROM affix_grant_wording_link l
                    JOIN stats t ON t.id=l.effect_id AND t.realm='tw'
                    JOIN stats e ON e.id=l.effect_id AND e.realm='en'
                    WHERE l.mod_id=?
                """, (mod_id,)).fetchone()
                assert (level,effect_id) == expected
                samples[mod_id] = {"skill_level":level,"effect_id":effect_id,"tw":tw,"en":en}
            envy_levels = [row[0] for row in db.execute("""
                SELECT DISTINCT skill_level FROM affix_grant_wording_link
                WHERE effect_id='explicit.effect_2236653998' ORDER BY skill_level
            """)]
            assert envy_levels == [1, 15, 25]
            assert db.execute("SELECT COUNT(*) FROM affix_effect_link").fetchone() == (8,)
            assert db.execute("SELECT COUNT(*) FROM terms WHERE origin='legacy'").fetchone() == (957,)
    print(json.dumps({"wording_links":84,"effect_ids":61,"samples":samples,"envy_levels":envy_levels,
                      "actual_update_rollback_pass":True}, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main(*(Path(p) for p in sys.argv[1:]))
