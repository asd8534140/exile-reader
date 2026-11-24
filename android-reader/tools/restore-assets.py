#!/usr/bin/env python3
"""Restore byte-identical large assets into a Lite hand-off from the matching full source archive.

Default lock: tools/assets-v1.8.0.lock.json (v1.8.0). Pass --lock tools/assets-v1.7.9.lock.json for v1.7.9.
"""
import argparse
import hashlib
import json
from pathlib import Path
import sys
from zipfile import ZipFile

root = Path(__file__).resolve().parent.parent
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("archive", nargs="?", type=Path)
parser.add_argument("--check", action="store_true", help="Verify the local assets only")
parser.add_argument("--lock", type=Path, default=root / "tools/assets-v1.8.0.lock.json")
args = parser.parse_args()
lock = json.loads(args.lock.read_text())

def matches(data, digest):
    return hashlib.sha256(data).hexdigest() == digest

def pending():
    return [name for name, digest in lock.items()
            if not (root / name).is_file() or not matches((root / name).read_bytes(), digest)]

missing = pending()
if missing and not args.check:
    if not args.archive:
        parser.error("Supply the matching full source ZIP (e.g. POE-Reader-Source-v1.8.0.zip)")
    with ZipFile(args.archive) as source:
        for name, digest in lock.items():
            if not matches(source.read("android-reader/" + name), digest):
                sys.exit(f"Archive checksum mismatch: {name}")
        for name in missing:
            destination = root / name
            destination.parent.mkdir(parents=True, exist_ok=True)
            temporary = destination.with_name(destination.name + ".restore.tmp")
            temporary.write_bytes(source.read("android-reader/" + name))
            temporary.replace(destination)
    missing = pending()
if missing:
    sys.exit("Missing or mismatched assets:\n" + "\n".join(missing))
print(f"Verified {len(lock)} assets from {args.lock.name}")
