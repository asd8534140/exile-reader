import argparse
import hashlib
import json
import zipfile
from pathlib import Path

p=argparse.ArgumentParser(description="Create a local change-brain ZIP for the exact parent dataset")
p.add_argument("base_content_sha256")
p.add_argument("brain",choices=["claude","gpt"])
p.add_argument("version")
p.add_argument("stat_delta",type=Path)
p.add_argument("term_delta",type=Path)
p.add_argument("output",type=Path)
args=p.parse_args()
stats=args.stat_delta.read_bytes()
terms=args.term_delta.read_bytes()
meta={"format":1,"base_content_sha256":args.base_content_sha256,"brain":args.brain,"version":args.version,
      "stat_sha256":hashlib.sha256(stats).hexdigest(),"term_sha256":hashlib.sha256(terms).hexdigest()}
with zipfile.ZipFile(args.output,"w") as archive:
    for name,content in (("manifest.json",json.dumps(meta,sort_keys=True).encode()),
                         ("stat-delta.tsv",stats),("term-delta.tsv",terms)):
        info=zipfile.ZipInfo(name,(1980,1,1,0,0,0))
        archive.writestr(info,content,compress_type=zipfile.ZIP_DEFLATED)
