"""Run the original r8 compiler against the locked database for the AIROOM Worker."""
from concurrent.futures import ThreadPoolExecutor
from hashlib import sha256
from hmac import compare_digest
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import os
from pathlib import Path
import re
import sys
from threading import local
import unicodedata
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parent
DB = ROOT / "knowledge/catalog.sqlite"
DB_HASH = "1c10ff6439fa655edc476aa68f75b7e4be00123cc0dc0ad23520658220417eda"
sys.path.insert(0, str(ROOT / "engine/semantic-composite"))
from match import CompositeMatcher, affixes
import semantic_plan
from semantic_plan import SemanticPlanner
from trade_preview import REVIEWED

CAT = json.loads((ROOT / "knowledge/room-catalog.json").read_text())
HANDOFF = json.loads((ROOT / "knowledge/room-identities.json").read_text())
PREFIX = re.compile(r"^\s*(?:(?:請\s*)?(?:幫我(?:買|找|查價|查)|我想(?:買|找)|我要(?:買|找)|查價|搜尋|買|找))\s*:?[\s]*")
PRICE = re.compile(r"(?<![\d.a-z])(?:預算|價格)?\s*(?P<amount>\d{1,6}(?:\.\d{1,2})?)\s*"
                   r"(?P<currency>神聖石|混沌石|divine(?:\s+orbs?)?|chaos(?:\s+orbs?)?|[dc])"
                   r"\s*(?:以內|以下|內|封頂|or less\b)(?:的(?=\S))?", re.I)
STATE = local()
ENGINE = "r8-dual-handoff.15"

def load_brain(path, brain):
    names={"manifest.json","stat-delta.tsv","term-delta.tsv"}
    with ZipFile(path) as archive:
        if len(archive.infolist())!=3 or set(archive.namelist())!=names or any(
                item.file_size>(4096 if item.filename=="manifest.json" else 1024*1024) for item in archive.infolist()):
            raise ValueError("BrainPack entries or sizes do not match")
        meta=json.loads(archive.read("manifest.json"))
        stats_raw=archive.read("stat-delta.tsv")
        terms_raw=archive.read("term-delta.tsv")
    if (meta.get("brain")!=brain or meta.get("format")!=1 or
        meta.get("base_content_sha256")!="5a7212d492fc46ceb3ef8956118cfcda9af9242cb0eb74594f7bcba30c875c9e" or
        not re.fullmatch(r"[a-zA-Z0-9][a-zA-Z0-9._-]{0,39}",meta.get("version","")) or
        sha256(stats_raw).hexdigest()!=meta.get("stat_sha256") or
        sha256(terms_raw).hexdigest()!=meta.get("term_sha256")):
        raise ValueError("BrainPack identity, version, base or digest differs")
    def rows(raw, count):
        result=[]
        for line in raw.decode().splitlines():
            if not line or line.startswith("#"):
                continue
            fields=line.split("\t")
            if len(fields)!=count:
                raise ValueError("BrainPack row shape differs")
            result.append(fields)
        return result
    return rows(stats_raw,4),rows(terms_raw,5)

GPT_STATS, GPT_TERMS = load_brain(ROOT / "knowledge/repo-gpt-brain.zip","gpt")
optional_claude=os.environ.get("AIROOM_CLAUDE_BRAIN_PACK")
CLAUDE_STATS, CLAUDE_TERMS = load_brain(Path(optional_claude),"claude") if optional_claude else ([],[])

def planner(realm, aliases=(), enhanced=False):
    matcher = CompositeMatcher(DB, realm)
    if not enhanced:
        return SemanticPlanner(matcher)
    db = matcher.affixes.db
    by_key = matcher.affixes.by_key
    existing = matcher.affixes.aliases
    admitted = {}
    for row in CAT["stats"]:
        identifier = row["id"]
        choices = [rule for rule in by_key.values() if rule.get("ids")==[identifier] and
                   REVIEWED.get(rule["key"])==identifier]
        if len(choices)==1:
            rule = choices[0]
        elif not choices and identifier.startswith("pseudo."):
            wording = db.execute("SELECT text FROM stats WHERE realm=? AND id=?", (realm,identifier)).fetchone()
            if not wording or wording[0].count("#")!=1:
                continue
            key = "airoom_" + identifier.removeprefix("pseudo.pseudo_")
            rule = {"key":key,"terms":[row["label"]],"measure":"percent" if "#%" in wording[0] else "flat",
                    "domain":key,"ids":[identifier]}
            REVIEWED[key] = identifier
            semantic_plan.SAFE_CONCEPTS.add(key)
            by_key[key] = rule
        else:
            continue
        admitted[identifier] = rule
        for name in row["words"]:
            existing.setdefault(affixes.clean(name), rule)
    imported=[(name,identifier) for name,identifier,official,_ in [*CLAUDE_STATS,*GPT_STATS] if
              db.execute("SELECT 1 FROM stat_wordings WHERE realm='tw' AND id=? AND text=?",(identifier,official)).fetchone()]
    for name, identifier in [*imported, *((row["t"],row["v"]) for row in aliases if row.get("k")=="stat")]:
        candidates=[rule for rule in by_key.values() if rule.get("ids")==[identifier]
                    and REVIEWED.get(rule["key"])==identifier]
        if identifier in admitted:
            existing.setdefault(affixes.clean(name), admitted[identifier])
        elif len(candidates)==1 and db.execute("SELECT 1 FROM stats WHERE realm=? AND id=?",(realm,identifier)).fetchone():
            existing.setdefault(affixes.clean(name),candidates[0])
    matcher.affixes.alias_pattern = re.compile("|".join(affixes.pattern(name) for name in
        sorted(existing,key=lambda name:(-len(name),name))))
    return SemanticPlanner(matcher)

def get_planner(realm, aliases=(), enhanced=False):
    key=(realm,enhanced,tuple(sorted((row["t"],row["k"],row["v"]) for row in aliases)) if enhanced else ())
    cache=getattr(STATE,"cache",None)
    if cache is None:
        STATE.cache=cache={}
    if key not in cache:
        if len(cache)>=6:
            cache.pop(next(iter(cache))).matcher.affixes.db.close()
        cache[key]=planner(realm,aliases,enhanced)
    return cache[key]

def normalize(raw, parser, aliases=()):
    text=unicodedata.normalize("NFKC",raw)
    offsets=list(range(len(raw))) if len(text)==len(raw) else [i for i,ch in enumerate(raw)
        for _ in unicodedata.normalize("NFKC",ch)]
    def replace(pattern, change):
        nonlocal text,offsets
        pieces,mapping,last=[],[],0
        for match in pattern.finditer(text):
            replacement=change(match)
            pieces.extend([text[last:match.start()],replacement])
            start,end=match.span()
            mapping.extend(offsets[last:start])
            if end>start:
                mapping.extend(offsets[start+min(end-start-1,index*(end-start)//max(1,len(replacement)))]
                               for index in range(len(replacement)))
            last=end
        pieces.append(text[last:]);mapping.extend(offsets[last:])
        text,offsets="".join(pieces),mapping
    replace(PREFIX, lambda _: "")
    def budget(match):
        return "、標價最多"+match["amount"]+match["currency"].lower()+"、"
    replace(PRICE,budget)
    # Match only the existing BrainPack's explicit "each", retaining separate conjunctions.
    compound={}
    allowed={"火抗","冰抗","電抗","混抗","生命","魔力","力量","敏捷","智慧"}
    for kind,alias,parts,form,_ in [*CLAUDE_TERMS,*GPT_TERMS]:
        terms=parts.split("|")
        if kind=="compound" and form=="and_each" and 2<=len(terms)<=4 and len(set(terms))==len(terms) and set(terms)<=allowed:
            compound.setdefault(affixes.clean(alias),terms)
    if compound:
        each=re.compile(r"(?P<label>"+semantic_plan.alternatives(compound)+r")\s*(?:各|each\b)\s*"
                        r"(?P<bound>(?:至少|最多|不低於|不超過|>=|<=)?\s*\d{1,5}\s*%?(?:以上|以下)?)",
                        re.I)
        replace(each,lambda match:"、".join(term+match["bound"] for term in compound[affixes.clean(match["label"])]))
    # Drop a grammatical particle only immediately before a recognized identity at a clause edge.
    identities=semantic_plan.alternatives(parser.identity_labels)
    def particle(match):
        nodes,_=parser.segment(text[:match.start()])
        if nodes and nodes[-1]["type"] in ("STAT","PRICE","PANEL","OPTION") and not nodes[-1].get("semanticOnly"):
            return "、"
        return match.group()
    replace(re.compile(r"的(?=(?:"+identities+r")(?:$|[、,\s]))", re.I),particle)
    realm=parser.matcher.affixes.realm
    confirmed={row["term"]:row["tw" if realm=="tw" else "en"] for row in HANDOFF["confirmedAliases"]}
    for kind,alias,en,tw,_ in [*CLAUDE_TERMS,*GPT_TERMS]:
        if kind not in ("unique","base") or not alias or not en or not tw:
            continue
        if HANDOFF["identities"]["tw"].get(tw,[None])[0]!=kind or HANDOFF["identities"]["en"].get(en,[None])[0]!=kind:
            continue
        if ([en,tw] in HANDOFF["pairs"]) and affixes.clean(alias) not in parser.identity_labels:
            confirmed.setdefault(affixes.clean(alias),tw if realm=="tw" else en)
    for row in aliases:
        if row.get("k")=="unique":
            name=row.get("tw") if realm=="tw" else row.get("v")
            if name in HANDOFF["identities"][realm] and HANDOFF["identities"][realm][name][0]=="unique":
                confirmed.setdefault(row["t"],name)
        if row.get("k")=="category":
            exact=CAT["categories"]
            target=next((x["label"] for x in exact if x["id"]==row["v"]),None)
            if target not in parser.identity_labels:
                target=next((key for key,value in parser.category_labels.items() if value["id"]==row["v"]),None)
            if target in parser.identity_labels:
                confirmed.setdefault(row["t"],target)
    if confirmed:
        replace(re.compile(r"(?<![a-z])(?:"+semantic_plan.alternatives(confirmed)+r")(?![a-z])",re.I),
                lambda match:confirmed[match.group().lower()])
    return text, offsets

def analyze(raw, realm, aliases=()):
    base=get_planner(realm).plan(raw)
    if base["preview"]["trade_json"] is not None:
        return base
    updated=get_planner(realm,aliases,True)
    normalized,offsets=normalize(raw,updated,aliases)
    plan=updated.plan(normalized)
    if plan["preview"]["trade_json"] is not None or len(plan["clarifications"])<=len(base["clarifications"]):
        for row in [*plan["nodes"],*plan["clarifications"]]:
            start,end=row.get("start"),row.get("end")
            if isinstance(start,int) and isinstance(end,int) and 0<=start<end<=len(offsets):
                row.update(start=offsets[start],end=offsets[end-1]+1,raw=raw[offsets[start]:offsets[end-1]+1])
        plan["raw"]=raw
        plan["preview"]["phrase"]=raw
        plan["airoom_normalized"]=normalized
        return plan
    return base

def response(raw, realm, aliases=()):
    plan=analyze(raw,realm,aliases)
    known=[{k:node[k] for k in ("type","raw","start","end","category","concept","number","upper","bounds","comparison","normalized","officialIds")
            if k in node} for node in plan["nodes"] if node["type"] not in ("UNKNOWN","OPERATOR") and
            not node.get("semanticOnly") and not node.get("scopeUnresolved") and not node.get("choice_concepts")]
    unknown=[]
    for row in plan["clarifications"]:
        text=row.get("raw")
        if not text:
            continue
        candidates=[{"id":c["entity"]["id"],"type":c["entity"]["type"],
                     "term":c.get("evidence",{}).get("matched_name"),"recallOnly":True}
                    for c in row.get("candidates",[])[:3] if c.get("entity",{}).get("id")]
        unknown.append({"text":text,"reason":row["reason"],"start":row.get("start"),"end":row.get("end"),
                        "candidates":candidates})
    return {"engine":ENGINE,"trade":plan["preview"]["trade_json"],"known":known,"unresolved":unknown}

def verify_db():
    if sha256(DB.read_bytes()).hexdigest()!=DB_HASH:
        raise SystemExit("Locked handoff.15 checksum differs")

class Handler(BaseHTTPRequestHandler):
    def do_POST(self):
        token=os.environ.get("AIROOM_R8_TOKEN","")
        remote=self.client_address[0] not in ("127.0.0.1","::1")
        if (remote or token) and (not token or not compare_digest(self.headers.get("Authorization",""),"Bearer "+token)):
            return self.send_error(401)
        if self.path!="/plan":
            return self.send_error(404)
        try:
            length=int(self.headers["Content-Length"])
            if not 1<=length<=32768:
                return self.send_error(413)
            data=json.loads(self.rfile.read(length))
            raw,realm=data["text"],data["realm"]
            aliases=data.get("aliases",[])
            if not isinstance(raw,str) or not 1<=len(raw)<=1000 or realm not in ("tw","en") or not isinstance(aliases,list) or len(aliases)>128:
                return self.send_error(400)
            if any(not isinstance(row,dict) or row.get("k") not in ("category","unique","stat")
                   or not all(isinstance(row.get(k),str) and len(row[k])<=160 for k in ("t","v")) for row in aliases):
                return self.send_error(400)
            # Pool owns SQLite connections and warm lexical indexes.
            result=self.server.pool.submit(response,raw,realm,aliases).result(timeout=9)
            payload=json.dumps(result,ensure_ascii=False,allow_nan=False).encode()
        except (ValueError,TypeError,KeyError):
            return self.send_error(400)
        except (TimeoutError, OSError):
            return self.send_error(503)
        self.send_response(200)
        self.send_header("Content-Type","application/json")
        self.send_header("Content-Length",str(len(payload)))
        self.end_headers()
        self.wfile.write(payload)

    def log_message(self,*args):
        pass

if __name__=="__main__":
    verify_db()
    host=os.environ.get("AIROOM_R8_HOST","127.0.0.1")
    if host not in ("127.0.0.1","::1") and not os.environ.get("AIROOM_R8_TOKEN"):
        raise SystemExit("A bearer token is required for non-loopback binding")
    with ThreadPoolExecutor(max_workers=2) as pool:
        with ThreadingHTTPServer((host,int(os.environ.get("PORT","8766"))),Handler) as server:
            server.pool=pool
            server.serve_forever()
