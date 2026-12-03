import json, os, subprocess
repo=os.environ["GITHUB_REPOSITORY"]
run=int(os.environ["GITHUB_RUN_ID"])
def pages(path,key):
    raw=subprocess.check_output(["gh","api","--paginate","--slurp","repos/"+repo+"/"+path+"?per_page=100"])
    return [row for page in json.loads(raw) for row in page[key]]
def remove(path):
    subprocess.run(["gh","api","--silent","--method","DELETE","repos/"+repo+"/"+path],check=True)
runs=pages("actions/runs","workflow_runs")
keep={47057920835, run}
seen=set()
for r in sorted(runs,key=lambda x:x["id"],reverse=True):
    key=r["workflow_id"]
    if r["conclusion"]=="success" and any(word in r["name"].lower() for word in ("deploy","release","production","rollback")) and key not in seen:
        keep.add(r["id"])
        seen.add(key)
old={r["id"] for r in runs if r["id"]<run and r["status"]=="completed" and r["id"] not in keep}
arts=[a for a in pages("actions/artifacts","artifacts") if (a.get("workflow_run") or {}).get("id") in old]
deleted=0
for a in arts:
    remove("actions/artifacts/"+str(a["id"]))
    deleted+=a["size_in_bytes"]
print(f"Artifacts removed: {len(arts)}, bytes: {deleted}",flush=True)
for rid in sorted(old):
    remove("actions/runs/"+str(rid))
print(f"Historical runs removed: {len(old)}",flush=True)
