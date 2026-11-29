#!/usr/bin/env python3
"""Create the format-2 update ZIP consumed by PureBrainStore."""
import argparse
import hashlib
import json
from pathlib import Path
import zipfile

HERE=Path(__file__).resolve().parent
PATHS=("catalog.sqlite","catalog.lock.json","freeze.json","sources.tsv","grammar.json",
       "LICENSE-PathOfBuilding.md","LICENSE-ExileAppraiser.txt","LICENSE-Awakened-PoE-Trade.txt","NOTICE.md")

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output",type=Path)
    args=parser.parse_args()
    metadata=json.loads((HERE/"catalog.lock.json").read_text())
    checks={name:hashlib.sha256((HERE/name).read_bytes()).hexdigest() for name in PATHS}
    if checks["catalog.sqlite"]!=metadata["catalog_sha256"]:
        raise ValueError("wrong database for this lock")
    manifest={"format":2,"profile":"gpt-pure","game":"POE1","game_version":"3.30","version":metadata["version"],
              "catalog_sha256":checks["catalog.sqlite"],"files":checks}
    with zipfile.ZipFile(args.output,"w") as zip:
        for name, data in (("manifest.json",json.dumps(manifest,sort_keys=True,separators=(",", ":")).encode()),)+tuple(
            (i,(HERE/i).read_bytes()) for i in PATHS):
            zip.writestr(zipfile.ZipInfo(name,(1980,1,1,0,0,0)),data,compress_type=zipfile.ZIP_DEFLATED,compresslevel=9)
    print(hashlib.sha256(args.output.read_bytes()).hexdigest(),args.output.stat().st_size,args.output.name)

if __name__=="__main__":
    main()
