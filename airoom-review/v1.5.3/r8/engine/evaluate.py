#!/usr/bin/env python3
"""Score frozen outputs against independently reviewed cases and the official catalog."""
import argparse
from collections import Counter
import hashlib
import json
from pathlib import Path
from urllib.parse import parse_qs, urlsplit
from query import Resolver
from build_catalog import norm, rows

HERE=Path(__file__).resolve().parent

def source_key(url):
    p=urlsplit(url)
    if "gamer.com.tw" in p.netloc:
        q=parse_qs(p.query)
        return (p.netloc.removeprefix("www.").removeprefix("m."),p.path,
                q.get("bsn"),q.get("snA",q.get("sn")))
    return (p.netloc.removeprefix("www."),p.path.rstrip("/"))

def filtered(result, section, id):
    return result["filters"].get(section,{}).get("filters",{}).get(id)

def subsumes(part,total):
    return isinstance(total,dict) and all(total.get(k)==v for k,v in part.items())

def grade(row, result):
    gold=row["gold"]
    gaps=[]
    wrong=False
    for key in ("name","type"):
        if key not in gold:
            continue
        actual=(result["item"] or {}).get("base" if key=="type" else key)
        if gold[key]!=actual:
            gaps.append(key)
            wrong|=actual is not None
    for group, fields in gold.get("filter",{}).items():
        for key,value in fields.items():
            actual=filtered(result,group,key)
            if value!=actual:
                gaps.append(group+"."+key)
                wrong|=actual is not None
    for key,value in gold.get("stats",{}).items():
        actual=result["stats"].get(key)
        if value!=actual:
            gaps.append(key)
            wrong|=actual is not None
    for fact in gold.get("facts",[]):
        if not any(subsumes(fact,value) for value in result["facts"]):
            gaps.append("fact:"+fact["kind"])
    if gold["confirm"]!=result["needs_confirmation"]:
        gaps.append("confirmation")
        wrong|=gold["confirm"] and result["trade_json"] is not None
    if gold.get("no_trade") and result["trade_json"] is not None:
        gaps.append("unexpected-trade-draft")
        wrong=True
    if not gold["confirm"]:
        if result["leftover"]:
            gaps.append("leftover")
        payload=result["trade_json"]
        if not payload:
            gaps.append("trade-json-missing")
        else:
            query=payload["query"]
            for k in ("name","type"):
                if k in gold and query.get(k)!=gold[k]:
                    gaps.append("trade-json:"+k)
                    wrong|=k in query
            actual_filters={f["id"]:f["value"] for g in query["stats"] for f in g["filters"]}
            if actual_filters!=gold.get("stats",{}):
                gaps.append("trade-json:stats differ")
                wrong|=bool(set(actual_filters)-set(gold.get("stats",{})))
            for group, fields in gold.get("filter",{}).items():
                for key,val in fields.items():
                    if query["filters"].get(group,{}).get("filters",{}).get(key)!=val:
                        gaps.append("trade-json:"+group+"."+key)
    # A draft that silently drops a required category or filter is a wrong recognition too.
    wrong |= bool(gaps and result["trade_json"] is not None)
    return {"pass":not gaps,"gaps":gaps,"wrong_recognition":wrong}

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("database",type=Path)
    p.add_argument("holdout",type=Path)
    p.add_argument("out",type=Path)
    a=p.parse_args()
    freeze=json.loads((HERE/"freeze.json").read_text())
    for f,sha in freeze["files"].items():
        path=a.database if f=="catalog.sqlite" else HERE/f
        if hashlib.sha256(path.read_bytes()).hexdigest()!=sha:
            raise ValueError("frozen file changed: "+f)
    training={str(source_key(r[1])) for r in rows(HERE/"sources.tsv")}
    a.out.mkdir(parents=True,exist_ok=True)
    q=Resolver(a.database)
    summary={"formal":[],"holdout":{},"attested_alias_table":[]}
    formal=[]
    for realm in ("tw","en"):
        for kind in ("unique","base"):
            counts=Counter()
            for entry in q.db.execute("SELECT DISTINCT name,base,discriminator FROM items WHERE realm=? AND kind=? ORDER BY name,base,discriminator",(realm,kind)):
                matched=q.formal(entry["name"],realm,kind)
                counts["tested"]+=1
                valid=any((o["name"],o["base"],o["discriminator"])==tuple(entry) for o in matched)
                counts["indexed"]+=int(valid)
                # Bare base name collision with a same-name unique is a real resolver issue, not an index miss.
                exact=q.formal(entry["name"],realm)
                if len(exact)==1 and valid:
                    result=q.parse(entry["name"],realm)
                    req=result["trade_json"]
                    good=req and req["query"]["type"]==entry["base"]
                    good=good and ("name" not in req["query"] if kind=="base" else req["query"].get("name")==entry["name"])
                    counts["exact_trade_json"]+=int(bool(good))
                else:
                    counts["needs_variant_confirmation"]+=1
                    formal.append({"realm":realm,"kind":kind,"name":entry["name"],"type":entry["base"],"candidates":exact})
            summary["formal"].append({"realm":realm,"kind":kind,**counts})
    (a.out/"formal-ambiguities.json").write_text(json.dumps(formal,ensure_ascii=False,indent=2)+"\n")

    for realm in ("tw","en"):
        active=q.db.execute("SELECT DISTINCT alias,target FROM terms WHERE kind='unique' AND status='active'").fetchall()
        results=[]
        for alias,target in active:
            opts=q.paired(target,realm,"unique")
            actual=q.parse(alias,realm)
            seen=actual["item"] or {}
            good=any(o["name"]==seen.get("name") and o["base"]==seen.get("base") for o in opts)
            results.append({"alias":alias,"target":target,"identity_ok":good,"draft":actual["trade_json"] is not None,
                            "confirmed":actual["needs_confirmation"],"leftover":actual["leftover"]})
        summary["attested_alias_table"].append({"realm":realm,"tested":len(results),"identity_ok":sum(r["identity_ok"] for r in results)})
        (a.out/f"alias-{realm}.json").write_text(json.dumps(results,ensure_ascii=False,indent=2)+"\n")

    with (a.out/"holdout-results.jsonl").open("w") as output:
        for line in a.holdout.read_text().splitlines():
            row=json.loads(line)
            if str(source_key(row["source"])) in training:
                raise ValueError("training/holdout source overlap: "+row["id"])
            result=q.parse(row["input"],row["realm"])
            verdict=grade(row,result)
            counts=summary["holdout"].setdefault(row["category"],Counter())
            counts["tested"]+=1
            counts["pass"]+=verdict["pass"]
            counts["wrong_recognition"]+=verdict["wrong_recognition"]
            counts["needs_confirmation"]+=result["needs_confirmation"]
            counts["paid_ai_calls"]+=result["paid_ai_calls"]
            print(json.dumps({**row,"result":result,"verdict":verdict},ensure_ascii=False,separators=(",",":")),file=output)
    (a.out/"summary.json").write_text(json.dumps(summary,ensure_ascii=False,indent=2)+"\n")
    print(json.dumps(summary,ensure_ascii=False,indent=2))

if __name__=="__main__":
    main()
