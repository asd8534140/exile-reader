#!/usr/bin/env python3
"""Verify a recovered v0.5 output or reproduce the identical pack locally."""

import argparse
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import json
import shutil
import subprocess
import sys
import tempfile
from urllib.request import urlopen
from zipfile import ZipFile

from build import DICT, POB, STAGES, sha

HERE = Path(__file__).resolve().parent
LOCK = json.loads((HERE / "delivery-v0.5.json").read_bytes())
CORE = HERE.parent / "assets/poe1/zh-Hant-TW"
DICT_PATH = "pob-zh-engine/dist/Data/poe1/zh-rTW/"


def check(data, expected, label):
    if len(data) != expected["bytes"] or sha(data) != expected["sha256"]:
        raise ValueError(f"Size or SHA-256 differs for {label}")


def verify(folder):
    expected_paths = {name for name in LOCK["files"] if name.startswith("runtime/")}
    actual_paths = {f.relative_to(folder).as_posix() for f in (folder / "runtime").iterdir()}
    if actual_paths != expected_paths:
        raise ValueError("runtime/ must contain exactly the six frozen JSON files")

    all_keys = {}
    for filename, expected in LOCK["files"].items():
        path = folder / filename
        data = path.read_bytes()
        check(data, expected, filename)
        if filename.startswith("runtime/"):
            obj = json.loads(data)
            if (obj["patterns"] != [] or obj["meta"]["pobCommit"] != POB
                    or obj["meta"]["locale"] != "zh-Hant-TW"):
                raise ValueError(f"Unexpected runtime metadata or patterns in {filename}")
            if all_keys.keys() & obj["exact"].keys():
                raise ValueError(f"Duplicate runtime keys in {filename}")
            all_keys.update(obj["exact"])

    glyphs = (folder / "glyphs.txt").read_text(encoding="utf-8").rstrip("\n")
    if set(glyphs) != set("".join(all_keys.values())):
        raise ValueError("glyphs.txt does not match the verified dictionaries")
    if len(all_keys) != LOCK["runtimeKeys"]:
        raise ValueError("Runtime key count differs")
    print(f"Verified {len(all_keys):,} exact keys across 6 files, "
          f'{LOCK["runtimeJsonBytes"]:,} bytes: {folder.resolve()}')


def pinned_inputs():
    pins = {}
    for stage in STAGES:
        report = json.loads((HERE / f"{stage}.report.json").read_bytes())
        for path, digest in report["inputsSha256"].items():
            if path in pins and pins[path] != digest:
                raise ValueError(f"Conflicting input hashes: {path}")
            pins[path] = digest
    return pins


def source_url(name):
    prefix, path = name.split("/", 1)
    parts = {
        "pob": ("PathOfBuildingCommunity/PathOfBuilding", f"{POB}/{path}"),
        "dict": ("Hsiung-Shao/PobTools-zh", f"{DICT}/{DICT_PATH}{path}"),
        "ggg": ("grindinggear/skilltree-export", path),
    }
    repo, target = parts[prefix]
    return f"https://raw.githubusercontent.com/{repo}/{target}"


def prepare_source(cache, name, digest, fetch):
    path = cache / name
    if path.is_file():
        if sha(path.read_bytes()) != digest:
            raise ValueError(f"Input SHA-256 differs: {path}")
        return path
    if not fetch:
        raise ValueError(f"Missing pinned input: {path}")
    with urlopen(source_url(name), timeout=30) as response:
        data = response.read()
    if sha(data) != digest:
        raise ValueError(f"Downloaded input SHA-256 differs: {name}")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)
    return path


def generate(args):
    folder = args.folder.resolve()
    if folder.exists():
        verify(folder)
        return
    folder.parent.mkdir(parents=True, exist_ok=True)
    pins = pinned_inputs()
    db_pin = pins.pop("pure/handoff.15/catalog.sqlite")
    official = next(name for name in pins if name.startswith("ggg/"))
    with tempfile.TemporaryDirectory(dir=folder.parent, prefix=".pob-v05-") as work:
        work = Path(work)
        if args.pure_zip:
            zip_data = args.pure_zip.read_bytes()
            check(zip_data, LOCK["pureZip"], str(args.pure_zip))
            with ZipFile(args.pure_zip) as archive:
                db_data = archive.read("catalog.sqlite")
            db = work / "catalog.sqlite"
            db.write_bytes(db_data)
        else:
            db = args.pure_db.resolve()
        if sha(db.read_bytes()) != db_pin:
            raise ValueError("Pure catalog.sqlite must match the frozen handoff.15 SHA-256")

        with ThreadPoolExecutor(max_workers=8) as pool:
            list(pool.map(lambda item: prepare_source(args.cache, *item, args.fetch_public),
                          sorted(pins.items())))
        stage_output = work / "stages"
        for stage in STAGES:
            subprocess.run(
                [sys.executable, str(HERE / "build.py"), stage, "--pob", str(args.cache / "pob"),
                 "--dictionary", str(args.cache / "dict"), "--official-tree", str(args.cache / official),
                 "--pure", str(db), "--lua", args.lua, "--output", str(stage_output)],
                check=True,
            )
            expected = json.loads((HERE / f"{stage}.report.json").read_bytes())["outputsSha256"]
            for name, digest in expected.items():
                if sha((stage_output / name).read_bytes()) != digest:
                    raise ValueError(f"Intermediate output SHA-256 differs: {name}")
        assembly = work / "assembly"
        subprocess.run(
            [sys.executable, str(HERE / "assemble.py"), "--core", str(CORE),
             "--generated", str(stage_output), "--output", str(assembly)],
            check=True,
        )
        verify(assembly)
        # Preserve only the verified integration assets. The staging output contains
        # diagnostic data, including the 18,500 disabled dynamic candidates.
        deliverable = work / "delivery"
        deliverable.mkdir()
        shutil.move(assembly / "runtime", deliverable)
        shutil.move(assembly / "glyphs.txt", deliverable)
        deliverable.rename(folder)
    print(f"Local integration files: {folder / 'runtime'} and {folder / 'glyphs.txt'}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    modes = parser.add_subparsers(dest="mode", required=True)
    modes.add_parser("verify", help="verify an already recovered assembly").add_argument(
        "folder", type=Path)
    build = modes.add_parser("generate", help="reproduce a frozen local assembly")
    build.add_argument("folder", type=Path)
    build.add_argument("--cache", type=Path, required=True)
    build.add_argument("--fetch-public", action="store_true")
    build.add_argument("--lua", default="texlua")
    source = build.add_mutually_exclusive_group(required=True)
    source.add_argument("--pure-zip", type=Path)
    source.add_argument("--pure-db", type=Path)
    args = parser.parse_args()
    try:
        if args.mode == "verify":
            verify(args.folder)
        else:
            generate(args)
    except (OSError, ValueError, subprocess.CalledProcessError) as exc:
        parser.exit(1, f"PoB v0.5 delivery: {exc}\n")


if __name__ == "__main__":
    main()
