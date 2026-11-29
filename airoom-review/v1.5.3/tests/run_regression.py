"""Re-run the unchanged 500 and verify independent expected results offline."""
import argparse
import csv
import hashlib
import json
from pathlib import Path
import sys

ROOT=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/"r8"))
import service

def trade(plan):
    return plan["preview"]["trade_json"]

def main(baseline,out):
    service.verify_db()
    source=ROOT/"tests/questions.tsv"
    cases=list(csv.reader(source.open(encoding="utf-8"),delimiter="\t"))
    expected={}
    for path in baseline.glob("[0-9]*.jsonl"):
        for l in path.read_text().splitlines():
            row=json.loads(l)
            expected[row["id"]]=row
    assert len(cases)==len(expected)==500
    out.mkdir(parents=True,exist_ok=True)
    passed=before=retained=added=0
    summaries=[]
    for start in range(0,500,50):
        batch=[]
        for identifier,level,raw in cases[start:start+50]:
            old=expected[int(identifier)]
            assert raw==old["raw"] and level==old["level"]
            previous=trade(old["plan"])
            plan=service.analyze(raw,"tw")
            current=trade(plan)
            assert plan["raw"]==raw and not plan["preview"]["live_query"]
            if previous:
                before+=1
                assert current==previous,(identifier,raw,previous,current)
                retained+=1
            if current:
                passed+=1
                added+=not previous
            batch.append({"id":int(identifier),"text":raw,"status":plan["status"],"trade":current,
                          "nodes":plan["nodes"],"clarifications":[{k:x.get(k) for k in ("start","end","raw","reason")}
                            for x in plan["clarifications"]]})
        path=out/f"{start+1:03}-{start+50:03}.jsonl"
        content="".join(json.dumps(row,ensure_ascii=False,separators=(",",":"))+"\n" for row in batch)
        temp=path.with_suffix(".tmp")
        temp.write_text(content,encoding="utf-8")
        temp.replace(path)
        progress={"through":start+50,"baseline_compiles":before,"new_compiles":passed,
                  "retained_identical":retained,"sha256":hashlib.sha256(content.encode()).hexdigest()}
        summaries.append(progress)
        print(json.dumps(progress),flush=True)
    held=[]
    historical=list(csv.reader((ROOT/"tests/holdout-final.tsv").open(encoding="utf-8"),delimiter="\t"))
    historical_ok=sum(trade(service.analyze(s,"tw")) is not None for _,_,s in historical)
    for row in json.loads((ROOT/"tests/independent.json").read_text()):
        plan=service.analyze(row["text"],row.get("realm","tw"))
        query=trade(plan)
        if not row["actionable"]:
            assert query is None,(row["text"],query)
        else:
            assert query is not None,(row["text"],[(x.get("raw"),x["reason"]) for x in plan["clarifications"]])
            stmt=query["query"]
            filters=stmt["filters"]
            stats={f["id"]:f["value"] for group in stmt["stats"] for f in group["filters"]}
            for stat,value in row.get("stats",{}).items():
                assert stats.get(stat)==value,(row["text"],stats)
            for section,fields in row.get("filters",{}).items():
                for field,value in fields.items():
                    assert filters.get(section,{}).get("filters",{}).get(field)==value,(row["text"],filters)
        held.append({"text":row["text"],"passed":True,"trade":query})
    summary={"baseline_sha256":hashlib.sha256(source.read_bytes()).hexdigest(),"fixed_total":500,
             "baseline_compiles":before,"compiled":passed,"retained_identical":retained,"additional_compiles":added,
             "historical_holdout_total":len(historical),"historical_holdout_compiled":historical_ok,
             "independent_passed":len(held),"independent":held,"batches":summaries,"paid_calls":0}
    (out/"summary.json").write_text(json.dumps(summary,ensure_ascii=False,indent=2)+"\n",encoding="utf-8")
    print(json.dumps({k:v for k,v in summary.items() if k not in ("independent","batches")},ensure_ascii=False),flush=True)

if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--baseline",type=Path,required=True)
    parser.add_argument("--out",type=Path,required=True)
    cfg=parser.parse_args()
    main(cfg.baseline,cfg.out)
