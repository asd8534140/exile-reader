"""Build additive format-2 batches and preserve frozen parent data."""
from hashlib import sha256
import json
from pathlib import Path
import shutil
import sqlite3

HERE = Path(__file__).resolve().parent
ASSETS = ("catalog.sqlite","sources.tsv","grammar.json","LICENSE-PathOfBuilding.md",
          "LICENSE-ExileAppraiser.txt","LICENSE-Awakened-PoE-Trade.txt","NOTICE.md")


def digest(path):
    return sha256(path.read_bytes()).hexdigest()


def extend(parent, output, expected_sha, version, key, populate, references):
    prior = parent / "catalog.sqlite"
    lock = json.loads((parent / "catalog.lock.json").read_text())
    if digest(prior) != expected_sha or lock["catalog_sha256"] != expected_sha:
        raise ValueError("frozen parent checksum mismatch")
    output.mkdir()
    for name in ASSETS:
        shutil.copyfile(parent / name, output / name)
    shutil.copyfile(HERE.parent / "make_zip.py", output / "make_zip.py")
    target = output / "catalog.sqlite"
    with sqlite3.connect(target.resolve().as_uri(), uri=True) as db:
        evidence = populate(db)
        db.execute("ATTACH DATABASE ? AS prior", (prior.resolve().as_uri() + "?mode=ro",))
        tables = [row[0] for row in db.execute("SELECT name FROM prior.sqlite_master WHERE type='table'")]
        for table in tables:
            assert table.isidentifier()
            assert db.execute(f"SELECT COUNT(*) FROM prior.{table}").fetchone() == db.execute(
                f"SELECT COUNT(*) FROM main.{table}").fetchone(), table
            assert not db.execute(
                f"SELECT * FROM prior.{table} EXCEPT SELECT * FROM main.{table} LIMIT 1"
            ).fetchone(), table
        assert db.execute("PRAGMA integrity_check").fetchone() == ("ok",)
    lock["parent"] = {"version":lock["version"],"catalog_sha256":expected_sha}
    lock["version"] = version
    lock["catalog_sha256"] = digest(target)
    lock[key] = {"counts":evidence["counts"],"references":references,
                 "script_sha256":digest(Path(populate.__code__.co_filename)),"packager_sha256":digest(Path(__file__))}
    (output/"catalog.lock.json").write_text(json.dumps(lock,ensure_ascii=False,indent=2)+"\n")
    freeze = {name:lock[name] for name in ("parent","version","catalog_sha256",key)}
    (output/"freeze.json").write_text(json.dumps(freeze,ensure_ascii=False,indent=2)+"\n")
    return {"freeze":freeze,**evidence}
